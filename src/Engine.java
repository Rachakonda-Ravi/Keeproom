package in.omkar.merge;

import android.graphics.*;
import android.media.*;
import android.view.Surface;
import java.io.*;
import java.nio.*;
import java.security.*;
import java.util.*;
import org.json.*;

class Engine {
  int W, H, q, ratio;
  long transitionUs = 500000;

  void config(android.content.SharedPreferences p, String id) {
    q = Output.get(p, id, 0);
    ratio = Output.get(p, id, 1);
    transitionUs = 1000L * Output.ms(p, id);
  }

  int steps(long span) {
    return Math.max(2, (int) (span / 100000));
  }

  void size(File f) throws Exception {
    int shortSide = new int[] {720, 1080, 2160}[q], limit = new int[] {1280, 1920, 3840}[q];
    double r = ratio == 1 ? 16. / 9 : ratio == 2 ? 9. / 16 : 1;
    if (ratio == 0) {
      ImageDecoder.decodeBitmap(
              ImageDecoder.createSource(f),
              (d, i, s) -> {
                W = i.getSize().getWidth();
                H = i.getSize().getHeight();
                d.setTargetSize(1, 1);
                d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
              })
          .recycle();
      r = (double) W / H;
    }
    int longer = Math.min(limit, 2 * (int) Math.round(shortSide * Math.max(r, 1 / r) / 2));
    shortSide = Math.max(2, 2 * (int) Math.round(longer / Math.max(r, 1 / r) / 2));
    W = r >= 1 ? longer : shortSide;
    H = r >= 1 ? shortSide : longer;
    require(
        Output.capable(W, H),
        "Encoder does not support "
            + W
            + " × "
            + H
            + ". Choose another size or ratio in Settings.");
  }

  final File dir;
  final JSONArray list;
  final Job job;
  ArrayList<File> audio = new ArrayList<>(), pics = new ArrayList<>(), movies = new ArrayList<>();

  Engine(Job j, JSONArray l) {
    dir = j.getFilesDir();
    list = l;
    job = j;
  }

  static Bitmap bitmap(File f, int width) throws Exception {
    return ImageDecoder.decodeBitmap(
        ImageDecoder.createSource(f),
        (d, i, s) -> {
          int w = i.getSize().getWidth(), h = i.getSize().getHeight();
          double scale = Math.min(1, Math.min((double) width / w, (double) width / h));
          d.setTargetSize(Math.max(1, (int) (w * scale)), Math.max(1, (int) (h * scale)));
          d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
        });
  }

  static MediaExtractor open(File f) throws Exception {
    MediaExtractor e = new MediaExtractor();
    try {
      e.setDataSource(f.getPath());
      return e;
    } catch (Exception x) {
      e.release();
      throw x;
    }
  }

  static int track(MediaExtractor e, String prefix) {
    for (int k = 0; k < e.getTrackCount(); k++)
      if (e.getTrackFormat(k).getString("mime").startsWith(prefix)) return k;
    return -1;
  }

  static long duration(MediaFormat f) {
    return f.containsKey("durationUs") ? f.getLong("durationUs") : 0;
  }

  static String time(long us) {
    long t = us / 1000000;
    return t >= 3600
        ? String.format(Locale.US, "%d:%02d:%02d", t / 3600, t / 60 % 60, t % 60)
        : String.format(Locale.US, "%d:%02d", t / 60, t % 60);
  }

  static void require(boolean good, String msg) throws IOException {
    if (!good) throw new IOException(msg);
  }

  static String ext(String mime) {
    switch (mime) {
      case "audio/mp4a-latm":
        return "m4a";
      case "audio/mpeg":
        return "mp3";
      case "audio/opus":
        return "ogg";
      case "audio/flac":
        return "flac";
      case "video/webm":
        return "webm";
      default:
        return mime.startsWith("video/") ? "mp4" : "wav";
    }
  }

  static JSONObject inspect(File f, String name) throws Exception {
    JSONObject x = new JSONObject();
    String kind = "image", suffix = "jpg";
    long us = 0;
    BitmapFactory.Options o = new BitmapFactory.Options();
    o.inJustDecodeBounds = true;
    BitmapFactory.decodeFile(f.getPath(), o);
    if (o.outWidth > 0) {
      Bitmap b = bitmap(f, 360);
      b.recycle();
      String e = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(o.outMimeType);
      if (e != null && e.matches("[a-z0-9]{2,6}")) suffix = e;
    } else {
      MediaExtractor ex = open(f);
      try {
        int v = track(ex, "video/"), a = track(ex, "audio/");
        require(v >= 0 || a >= 0, "Unsupported media");
        kind = v >= 0 ? "video" : "audio";
        MediaFormat fmt = ex.getTrackFormat(v >= 0 ? v : a);
        suffix = ext(fmt.getString("mime"));
        us = duration(fmt);
      } finally {
        ex.release();
      }
    }
    return x.put("id", UUID.randomUUID() + "." + suffix)
        .put("name", name)
        .put("type", kind)
        .put("us", us);
  }

  MediaFormat af, vf;
  long total;
  ArrayList<Long> lengths = new ArrayList<>();
  String warning = "";
  int normalizeCount;

  static Object field(MediaFormat f, String k) {
    return !f.containsKey(k)
        ? null
        : k.equals("mime")
            ? f.getString(k)
            : k.startsWith("csd") ? f.getByteBuffer(k) : f.getInteger(k);
  }

  static boolean same(MediaFormat a, MediaFormat b) {
    if (a == null || b == null) return a == b;
    for (String k :
        new String[] {
          "mime",
          "width",
          "height",
          "rotation-degrees",
          "sample-rate",
          "channel-count",
          "csd-0",
          "csd-1"
        }) if (!Objects.equals(field(a, k), field(b, k))) return false;
    return true;
  }

  void check(boolean smart) throws Exception {
    HashSet<String> hashes = new HashSet<>();
    int n = 0;
    boolean waiting = false;
    int previous = -1;
    for (int i = 0; i < list.length(); i++) {
      JSONObject item = list.getJSONObject(i);
      if (item.has("out")) continue;
      File f = new File(dir, item.getString("id"));
      String type = item.getString("type");
      n++;
      job.progress("Checking " + n);
      if (smart) {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(f)) {
          byte[] b = new byte[131072];
          int r;
          while ((r = in.read(b)) > 0) md.update(b, 0, r);
        }
        if (!hashes.add(Arrays.toString(md.digest()))) warning += "Repeated file at " + n + "\n";
        java.util.regex.Matcher m =
            java.util.regex.Pattern.compile(
                    "^(?:verse|sloka|track|photo|audio|img)?[ _-]*(\\d{1,4})(?!\\d)", 2)
                .matcher(item.getString("name"));
        if (m.find()) {
          int k = Integer.parseInt(m.group(1));
          if (previous >= 0 && (k < previous || k > previous + 1))
            warning += "Check numbering at " + n + "\n";
          previous = k;
        }
      }
      if (type.equals("image")) {
        require(
            !waiting && movies.isEmpty() && pics.size() == audio.size(),
            "Expected a recording before item " + n);
        pics.add(f);
        waiting = true;
        continue;
      }
      if (type.equals("audio")) {
        require(
            movies.isEmpty() && (pics.isEmpty() || waiting), "Expected a photo before item " + n);
        audio.add(f);
        waiting = false;
      } else {
        require(
            pics.isEmpty() && audio.isEmpty(),
            "Use videos alone or photos followed by recordings.");
        movies.add(f);
      }
      MediaExtractor e = open(f);
      try {
        int a = track(e, "audio/"), v = track(e, "video/");
        MediaFormat aa = a < 0 ? null : e.getTrackFormat(a),
            vv = v < 0 ? null : e.getTrackFormat(v);
        if (!pics.isEmpty() || (job.levels && movies.isEmpty())) {
          require(aa != null, "Missing sound at " + n);
          if (job.levels || !Convert.copy(aa)) normalizeCount++;
          af = Convert.aac();
        } else if (lengths.isEmpty()) {
          af = aa;
          vf = vv;
        } else
          require(
              same(af, aa) && same(vf, vv),
              "Item "
                  + n
                  + " uses different codecs, resolution or sound settings. Choose matching files.");
        long len = Math.max(a < 0 ? 0 : duration(aa), v < 0 ? 0 : duration(vv));
        require(len > 0, "Missing duration at " + n);
        total += len;
        lengths.add(len);
      } finally {
        e.release();
      }
    }
    require(!waiting && !lengths.isEmpty(), "Add a recording after each photo.");
    if (!pics.isEmpty())
      require(pics.size() == audio.size(), "Use alternating photos and recordings.");
  }

  MediaMuxer mux;
  int video = -1, sound = -1;

  void start(MediaFormat fmt) {
    if (fmt != null) {
      video = mux.addTrack(fmt);
      if (fmt.containsKey("rotation-degrees"))
        mux.setOrientationHint(fmt.getInteger("rotation-degrees"));
    }
    if (af != null) sound = mux.addTrack(af);
    mux.start();
  }

  int effect;

  void paint(Canvas c, Bitmap b, int alpha) {
    float s = Math.min((float) W / b.getWidth(), (float) H / b.getHeight()),
        w = b.getWidth() * s,
        h = b.getHeight() * s;
    Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
    p.setAlpha(alpha);
    c.drawBitmap(
        b, null, new RectF(W / 2f - w / 2, H / 2f - h / 2, W / 2f + w / 2, H / 2f + h / 2), p);
  }

  byte[] frame(File f, File prior, float pct) throws Exception {
    if (W == 0) size(f);
    Bitmap b = bitmap(f, Math.max(W, H));
    MediaCodec enc = MediaCodec.createEncoderByType("video/avc");
    Surface surf = null;
    try {
      MediaFormat fmt = MediaFormat.createVideoFormat("video/avc", W, H);
      fmt.setInteger("color-format", MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
      fmt.setInteger("bitrate", q == 2 ? 24000000 : 8000000);
      fmt.setInteger("frame-rate", 5);
      fmt.setInteger("i-frame-interval", 0);
      enc.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
      enc.start();
      Bitmap canvas = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
      Canvas c = new Canvas(canvas);
      c.drawColor(Color.BLACK);
      if (prior != null) {
        Bitmap before = bitmap(prior, Math.max(W, H));
        c.save();
        Effects.previous(c, effect, pct, W, H);
        paint(c, before, 255);
        c.restore();
        before.recycle();
        Effects.next(c, effect, pct, W, H);
        if (effect == 11) c.drawColor(Color.argb((int) (255 * Math.min(1, pct * 2)), 0, 0, 0));
      }
      int layer = c.saveLayerAlpha(0, 0, W, H, prior == null ? 255 : Effects.alpha(effect, pct));
      c.drawColor(Color.BLACK);
      paint(c, b, 255);
      c.restoreToCount(layer);
      int ix = enc.dequeueInputBuffer(3000000);
      require(ix >= 0, "No video input buffer");
      Image image = enc.getInputImage(ix);
      Image.Plane[] planes = image.getPlanes();
      int[] row = new int[W];
      ByteBuffer yy = planes[0].getBuffer(), uu = planes[1].getBuffer(), vv = planes[2].getBuffer();
      for (int y = 0; y < H; y++) {
        canvas.getPixels(row, 0, W, 0, y, W, 1);
        int yo = y * planes[0].getRowStride(),
            uo = y / 2 * planes[1].getRowStride(),
            vo = y / 2 * planes[2].getRowStride();
        int up = planes[1].getPixelStride(), vp = planes[2].getPixelStride();
        for (int x = 0; x < W; x++) {
          int rgb = row[x], r = rgb >> 16 & 255, g = rgb >> 8 & 255, bl = rgb & 255;
          yy.put(yo + x, (byte) (16 + ((66 * r + 129 * g + 25 * bl + 128) >> 8)));
          if (((x | y) & 1) == 0) {
            uu.put(uo + x / 2 * up, (byte) (128 + ((-38 * r - 74 * g + 112 * bl + 128) >> 8)));
            vv.put(vo + x / 2 * vp, (byte) (128 + ((112 * r - 94 * g - 18 * bl + 128) >> 8)));
          }
        }
      }
      canvas.recycle();
      enc.queueInputBuffer(ix, 0, W * H * 3 / 2, 0, 0);
      ix = enc.dequeueInputBuffer(3000000);
      if (ix >= 0) enc.queueInputBuffer(ix, 0, 0, 1000000, 4);
      MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
      for (int k = 0; k < 100; k++) {
        int idx = enc.dequeueOutputBuffer(info, 100000);
        if (idx == -2) {
          if (video < 0) {
            vf = enc.getOutputFormat();
            start(vf);
          } else require(same(vf, enc.getOutputFormat()), "Image encoder changed format");
        }
        if (idx >= 0) {
          if (info.size > 0 && (info.flags & 2) == 0) {
            byte[] data = new byte[info.size];
            enc.getOutputBuffer(idx).get(data);
            return data;
          }
          enc.releaseOutputBuffer(idx, false);
        }
      }
      throw new IOException("No frame received from the video encoder");
    } finally {
      enc.release();
      if (surf != null) surf.release();
      b.recycle();
    }
  }

  JSONObject run(boolean smart) throws Exception {
    String mime = af == null ? "" : af.getString("mime");
    boolean only = movies.isEmpty() && pics.isEmpty(),
        mp3 = only && mime.equals("audio/mpeg"),
        ogg = only && mime.equals("audio/opus");
    String suffix = only ? (mp3 ? "mp3" : ogg ? "ogg" : "m4a") : "mp4";
    File out = new File(dir, UUID.randomUUID() + "." + suffix);
    boolean ok = false;
    try (FileOutputStream raw = mp3 ? new FileOutputStream(out) : null) {
      if (!mp3) {
        mux = new MediaMuxer(out.getPath(), ogg ? MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG : 0);
        if (pics.isEmpty()) start(vf);
      }
      long base = 0;
      ByteBuffer buf = ByteBuffer.allocateDirect(8388608);
      MediaCodec.BufferInfo bi = new MediaCodec.BufferInfo();
      for (int i = 0; i < lengths.size(); i++) {
        job.progress("Merging " + (i + 1) + " of " + lengths.size());
        long len = lengths.get(i);
        long next = 0;
        if (effect != 0 && i > 0 && !pics.isEmpty()) {
          long span = Math.min(transitionUs, len / 2);
          int steps = steps(span);
          for (int k = 0; k < steps; k++) {
            ByteBuffer step =
                ByteBuffer.wrap(frame(pics.get(i), pics.get(i - 1), (k + 1) / (steps + 1f)));
            bi.set(0, step.capacity(), base + span * k / steps, 1);
            mux.writeSampleData(video, step, bi);
          }
          next = span;
        }
        ByteBuffer still = pics.isEmpty() ? null : ByteBuffer.wrap(frame(pics.get(i), null, 1));
        File src = (movies.isEmpty() ? audio : movies).get(i);
        File tmp = null;
        MediaExtractor e = open(src);
        try {
          if ((job.levels && movies.isEmpty())
              || still != null && !Convert.copy(e.getTrackFormat(track(e, "audio/")))) {
            job.progress("Converting audio " + (i + 1) + " of " + lengths.size());
            tmp = Convert.normalize(job, src, i + 1);
            e.release();
            e = open(tmp);
          }
          int a = track(e, "audio/"), v = track(e, "video/");
          if (a >= 0) e.selectTrack(a);
          if (v >= 0) e.selectTrack(v);
          int count = 0;
          long through = 0;
          while (e.getSampleTrackIndex() >= 0) {
            long t = e.getSampleTime();
            through = Math.max(t, through);
            if ((count++ % 500) == 0)
              job.progress(
                  "Merging "
                      + (i + 1)
                      + " of "
                      + lengths.size()
                      + "   ·   "
                      + time(base + t)
                      + " / "
                      + time(total));
            if (still != null && next <= t && next < len) {
              bi.set(0, still.capacity(), base + next, 1);
              still.rewind();
              mux.writeSampleData(video, still, bi);
              next += 5000000;
            }
            if (t >= 0 && t < len) {
              require(e.getSampleSize() <= buf.capacity(), "Oversized media frame");
              buf.clear();
              int size = e.readSampleData(buf, 0);
              bi.set(0, size, base + t, e.getSampleFlags() & 1);
              if (mp3) {
                buf.position(0);
                buf.limit(size);
                while (buf.hasRemaining()) raw.getChannel().write(buf);
              } else mux.writeSampleData(e.getSampleTrackIndex() == a ? sound : video, buf, bi);
            }
            if (!e.advance()) break;
          }
          require(count > 0, "Empty media file");
          if (still != null)
            require(
                Math.abs(through - len) < 500000, "Unexpected recording length at pair " + (i + 1));
        } finally {
          e.release();
          if (tmp != null) tmp.delete();
        }
        base += len;
      }
      if (!mp3) {
        if (!ogg) {
          bi.set(0, 0, total, 4);
          if (video >= 0) mux.writeSampleData(video, buf, bi);
          if (sound >= 0) mux.writeSampleData(sound, buf, bi);
        }
        mux.stop();
      }
      JSONObject x = inspect(out, "Merged." + suffix);
      require(Math.abs(x.getLong("us") - total) < 1500000 || mp3, "Output duration mismatch");
      ok = true;
      return x.put("id", out.getName())
          .put("out", smart ? "Smart Merge" : "Quick Merge")
          .put("count", lengths.size());
    } finally {
      if (mux != null) mux.release();
      if (!ok) out.delete();
    }
  }
}
