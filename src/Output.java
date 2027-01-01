package in.omkar.merge;

import android.content.SharedPreferences;
import android.media.*;

class Output {
  static String[] keys = {"quality", "ratio", "duration"};
  static String[] titles = {"Export quality", "Aspect ratio", "Transition duration"};
  static String[][] labels = {
    {"720p", "1080p", "4K"},
    {"Original", "16:9", "9:16", "Square"},
    {"0.25 s", "0.5 s", "0.75 s", "1 s", "1.5 s", "2 s"}
  };
  static int[] times = {250, 500, 750, 1000, 1500, 2000};

  static int get(SharedPreferences p, String id, int i) {
    return p.getInt(keys[i] + id, i == 2 ? 1 : 0);
  }

  static void copy(SharedPreferences p, String id) {
    SharedPreferences.Editor e = p.edit();
    for (int i = 0; i < 3; i++) e.putInt(keys[i] + id, get(p, "Default", i));
    e.apply();
  }

  static int ms(SharedPreferences p, String id) {
    return times[get(p, id, 2)];
  }

  static boolean capable(int w, int h) {
    try {
      for (MediaCodecInfo c : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
        if (!c.isEncoder()) continue;
        for (String t : c.getSupportedTypes())
          if (t.equals("video/avc"))
            return c.getCapabilitiesForType(t).getVideoCapabilities().isSizeSupported(w, h);
      }
    } catch (Exception ignored) {
    }
    return false;
  }

  static void show(Main m, boolean defaults) {
    String id = defaults ? "Default" : m.key;
    Main.Sheet s = m.new Sheet(defaults ? "New slideshow defaults" : "Project slideshow");
    for (int k = 0; k < 3; k++) {
      int i = k;
      int cur = get(m.p, id, i);
      s.row(
          titles[i] + "    ·    " + labels[i][cur],
          m.ink,
          () -> {
            Main.Sheet choice = m.new Sheet(titles[i]);
            for (int a = 0; a < labels[i].length; a++) {
              int j = a;
              boolean unavailable =
                  i == 0 && j == 2 && !capable(3840, 2160) && !capable(2160, 3840);
              choice.row(
                  labels[i][j] + (unavailable ? "   ·   Unavailable on this device" : ""),
                  unavailable ? m.sub : j == cur ? m.accent : m.ink,
                  () -> {
                    if (!unavailable && m.free()) m.p.edit().putInt(keys[i] + id, j).apply();
                    show(m, defaults);
                  });
            }
            choice.show();
          });
    }
    android.widget.TextView hint =
        m.label(
            (defaults ? "Applies only to new projects. " : "Applies only to this project. ")
                + "Original uses the first photo’s shape. Photos fit without cropping. Video-only"
                + " joins keep their source format.",
            14,
            m.sub);
    hint.setMaxLines(6);
    m.add(s.body, hint, -1, -2, 0);
    s.action(
        "Done",
        () -> {
          m.render();
          if (defaults) m.settings();
        });
    s.show();
  }
}
