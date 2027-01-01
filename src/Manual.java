package in.omkar.merge;

import android.media.*;
import java.io.*;
import java.nio.*;
import java.util.*;
import org.json.*;

class Manual extends Engine {
  final JSONArray clips, slides;
  int slide = 0;
  long until = 0, due = 0;
  ByteBuffer image;
  MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();

  Manual(Job j, JSONObject plan, int fx) throws Exception {
    super(j, plan.getJSONArray("audio"));
    clips = list;
    slides = plan.getJSONArray("images");
    effect = fx;
    for (int i = 0; i < clips.length(); i++)
      total += clips.getJSONObject(i).getLong("end") - clips.getJSONObject(i).getLong("start");
  }

  File input(JSONObject x) throws Exception {
    String id = x.getString("id");
    require(id.matches("[a-f0-9-]{36}[.][a-z0-9]{2,6}"), "Invalid project file");
    return new File(dir, id);
  }

  void visual(long at) throws Exception {
    while (due <= at && due < total) {
      if (due >= until) {
        JSONObject item = slides.getJSONObject(slide);
        long n = item.getLong("span");
        require(n > 0, "Photo has no duration");
        long start = until;
        until += n;
        if (slide > 0 && effect > 0) {
          long fade = Math.min(n / 2, transitionUs);
          int steps = steps(fade);
          for (int k = 0; k < steps; k++) {
            ByteBuffer bb =
                ByteBuffer.wrap(
                    frame(
                        input(item),
                        input(slides.getJSONObject(slide - 1)),
                        (k + 1) / (steps + 1f)));
            info.set(0, bb.capacity(), start + fade * k / steps, 1);
            mux.writeSampleData(video, bb, info);
          }
          due += fade;
        }
        image = ByteBuffer.wrap(frame(input(item), null, 1));
        slide++;
      }
      image.rewind();
      info.set(0, image.capacity(), due, 1);
      mux.writeSampleData(video, image, info);
      due = Math.min(until, due + 5000000);
    }
  }

  JSONObject export() throws Exception {
    require(total > 0, "Add a recording to the timeline");
    boolean show = slides.length() > 0;
    if (!show && clips.getJSONObject(0).getString("type").equals("video")) {
      Engine e = new Engine(job, clips);
      e.check(false);
      return e.run(false).put("out", "Manual Merge");
    }
    af = Convert.aac();
    File out = new File(dir, UUID.randomUUID() + (show ? ".mp4" : ".m4a"));
    boolean ok = false;
    try {
      mux = new MediaMuxer(out.getPath(), 0);
      if (show) visual(0);
      else start(null);
      ByteBuffer data = ByteBuffer.allocateDirect(1024 * 1024);
      MediaCodec.BufferInfo packet = new MediaCodec.BufferInfo();
      long base = 0, last = -1;
      for (int i = 0; i < clips.length(); i++) {
        JSONObject x = clips.getJSONObject(i);
        long a = x.getLong("start"), b = x.getLong("end");
        File source = input(x), tmp = null;
        job.progress("Exporting " + (i + 1) + " of " + clips.length());
        MediaExtractor e = open(source);
        try {
          int tr = track(e, "audio/");
          require(tr >= 0, "This clip has no soundtrack");
          if (job.levels || !Convert.copy(e.getTrackFormat(tr))) {
            tmp = Convert.normalize(job, source, i + 1);
            e.release();
            e = open(tmp);
            tr = track(e, "audio/");
          }
          e.selectTrack(tr);
          if (a > 0) e.seekTo(a, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
          int count = 0;
          long first = -1;
          while (e.getSampleTrackIndex() >= 0) {
            long t = e.getSampleTime();
            if (t >= b) break;
            if (t >= a) {
              if (first < 0) first = t;
              long pts = base + t - first;
              if (pts > last) {
                if (show) visual(pts);
                data.clear();
                int size = e.readSampleData(data, 0);
                packet.set(0, size, pts, 1);
                mux.writeSampleData(sound, data, packet);
                count++;
                last = pts;
              }
            }
            if (!e.advance()) break;
          }
          require(
              count > 0 && last >= base + b - a - 500000, "Incomplete audio in clip " + (i + 1));
          base += b - a;
        } finally {
          e.release();
          if (tmp != null) tmp.delete();
        }
      }
      if (show) visual(total - 1);
      packet.set(0, 0, total, 4);
      if (show) mux.writeSampleData(video, data, packet);
      mux.writeSampleData(sound, data, packet);
      mux.stop();
      JSONObject x = inspect(out, "Manual merge" + (show ? ".mp4" : ".m4a"));
      require(Math.abs(total - x.getLong("us")) < 500000, "Export length mismatch");
      ok = true;
      return x.put("id", out.getName()).put("out", "Manual Merge").put("count", clips.length());
    } finally {
      if (mux != null) mux.release();
      if (!ok) out.delete();
    }
  }
}
