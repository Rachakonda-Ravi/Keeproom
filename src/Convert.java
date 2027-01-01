package in.omkar.merge;

import android.media.*;
import java.io.*;
import java.nio.*;

// Normalize incompatible recordings to a common AAC-LC format. Stream PCM in bounded chunks.

final class Convert {
  static MediaFormat aac() {
    MediaFormat a = MediaFormat.createAudioFormat("audio/mp4a-latm", 48000, 1);
    a.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
    a.setInteger(MediaFormat.KEY_BIT_RATE, 128000);
    a.setByteBuffer("csd-0", ByteBuffer.wrap(new byte[] {0x11, (byte) 0x88}));
    return a;
  }

  static boolean copy(MediaFormat a) {
    return a != null
        && "audio/mp4a-latm".equals(a.getString("mime"))
        && a.getInteger("sample-rate") == 48000
        && a.getInteger("channel-count") == 1
        && a.getByteBuffer("csd-0") != null
        && (a.getByteBuffer("csd-0").get(0) & 248) == 16;
  }

  static File normalize(Job job, File file, int number) throws Exception {
    double gain = job.levels ? gain(file) : 1;
    MediaExtractor ex = Engine.open(file);
    MediaCodec dec = null, enc = null;
    MediaMuxer mux = null;
    File tmp = File.createTempFile("convert", ".m4a", job.getCacheDir());
    boolean ok = false;
    try {
      int tr = Engine.track(ex, "audio/");
      ex.selectTrack(tr);
      MediaFormat in = ex.getTrackFormat(tr);
      int rate = in.getInteger("sample-rate"), ch = in.getInteger("channel-count");
      dec = MediaCodec.createDecoderByType(in.getString("mime"));
      dec.configure(in, null, null, 0);
      dec.start();
      enc = MediaCodec.createEncoderByType("audio/mp4a-latm");
      MediaFormat fmt = aac();
      fmt.removeKey("csd-0");
      enc.configure(fmt, null, null, 1);
      enc.start();
      mux = new MediaMuxer(tmp.getPath(), 0);
      int out = -1;
      boolean srcDone = false, pcmDone = false, sent = false;
      MediaCodec.BufferInfo di = new MediaCodec.BufferInfo(), ei = new MediaCodec.BufferInfo();
      ByteBuffer pcm = ByteBuffer.allocate(262144).order(ByteOrder.LITTLE_ENDIAN);
      long phase = 0, frames = 0;
      long last = System.nanoTime();
      for (; ; ) {
        boolean progress = false;
        if (!srcDone && pcm.position() < 65536) {
          int i = dec.dequeueInputBuffer(0);
          if (i >= 0) {
            ByteBuffer buf = dec.getInputBuffer(i);
            int n = ex.readSampleData(buf, 0);
            if (n < 0) {
              dec.queueInputBuffer(i, 0, 0, 0, 4);
              srcDone = true;
            } else {
              dec.queueInputBuffer(i, 0, n, Math.max(0, ex.getSampleTime()), 0);
              ex.advance();
            }
            progress = true;
          }
        }
        if (!pcmDone && pcm.position() < 65536) {
          int i = dec.dequeueOutputBuffer(di, pcm.position() >= 8192 ? 0 : 700);
          if (i == -2) {
            MediaFormat f = dec.getOutputFormat();
            ch = f.getInteger("channel-count");
            rate = f.getInteger("sample-rate");
            Engine.require(
                rate >= 8000 && ch >= 1 && ch <= 8 && f.getInteger("pcm-encoding", 2) == 2,
                "Unsupported PCM format");
          }
          if (i >= 0) {
            ByteBuffer b = dec.getOutputBuffer(i).order(ByteOrder.LITTLE_ENDIAN);
            while (b.remaining() >= ch * 2) {
              int v = 0;
              for (int j = 0; j < ch; j++) v += b.getShort();
              phase += 48000;
              while (phase >= rate) {
                pcm.putShort((short) Math.max(-32768, Math.min(32767, (v / ch) * gain)));
                phase -= rate;
              }
            }
            pcmDone = (di.flags & 4) != 0;
            dec.releaseOutputBuffer(i, false);
            progress = true;
          }
        }
        if (!sent && (pcm.position() >= 8192 || pcmDone)) {
          int i = enc.dequeueInputBuffer(0);
          if (i >= 0) {
            ByteBuffer b = enc.getInputBuffer(i);
            pcm.flip();
            int lim = pcm.limit(), n = Math.min(lim, b.remaining()) & ~1;
            pcm.limit(n);
            b.put(pcm);
            pcm.limit(lim);
            pcm.compact();
            sent = pcmDone && n == 0;
            enc.queueInputBuffer(i, 0, n, frames * 1000000 / 48000, sent ? 4 : 0);
            frames += n / 2;
            progress = true;
          }
        }
        int k = enc.dequeueOutputBuffer(ei, progress ? 0 : 1000);
        if (k == -2) {
          out = mux.addTrack(enc.getOutputFormat());
          mux.start();
        }
        if (k >= 0) {
          if (ei.size > 0 && (ei.flags & 2) == 0 && ei.presentationTimeUs >= 0)
            mux.writeSampleData(out, enc.getOutputBuffer(k), ei);
          enc.releaseOutputBuffer(k, false);
          progress = true;
          if ((ei.flags & 4) != 0) break;
        }
        if (progress) last = System.nanoTime();
        else
          Engine.require(
              System.nanoTime() - last < 20000000000L, "Audio codec timed out at " + number);
      }
      mux.stop();
      ok = true;
      return tmp;
    } finally {
      if (dec != null) dec.release();
      if (enc != null) enc.release();
      if (mux != null) mux.release();
      ex.release();
      if (!ok) tmp.delete();
    }
  }

  static double gain(File file) throws Exception {
    MediaExtractor ex = Engine.open(file);
    MediaCodec dec = null;
    try {
      int tr = Engine.track(ex, "audio/");
      ex.selectTrack(tr);
      MediaFormat fmt = ex.getTrackFormat(tr);
      dec = MediaCodec.createDecoderByType(fmt.getString("mime"));
      dec.configure(fmt, null, null, 0);
      dec.start();
      MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
      boolean sent = false;
      double squares = 0;
      long count = 0;
      int peak = 1, ch = fmt.getInteger("channel-count");
      long last = System.nanoTime();
      for (; ; ) {
        if (!sent) {
          int k = dec.dequeueInputBuffer(2000);
          if (k >= 0) {
            int n = ex.readSampleData(dec.getInputBuffer(k), 0);
            sent = n < 0;
            dec.queueInputBuffer(
                k, 0, Math.max(n, 0), Math.max(0, ex.getSampleTime()), sent ? 4 : 0);
            if (!sent) ex.advance();
          }
        }
        int k = dec.dequeueOutputBuffer(info, 5000);
        if (k == -2) ch = dec.getOutputFormat().getInteger("channel-count");
        Engine.require(
            ch > 0 && ch <= 8 && System.nanoTime() - last < 20000000000L, "Audio analysis failed");
        if (k >= 0) {
          last = System.nanoTime();
          ByteBuffer b = dec.getOutputBuffer(k).order(ByteOrder.LITTLE_ENDIAN);
          while (b.remaining() >= ch * 2) {
            int v = 0;
            for (int j = 0; j < ch; j++) v += b.getShort();
            v /= ch;
            peak = Math.max(peak, Math.abs(v));
            if (Math.abs(v) > 100) {
              squares += (double) v * v;
              count++;
            }
          }
          dec.releaseOutputBuffer(k, false);
          if ((info.flags & 4) != 0) break;
        }
      }
      return count == 0
          ? 1
          : Math.min(31000. / peak, Math.min(8, 3277 / Math.sqrt(squares / count)));
    } finally {
      if (dec != null) dec.release();
      ex.release();
    }
  }
}
