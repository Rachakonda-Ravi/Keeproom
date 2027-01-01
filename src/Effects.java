package in.omkar.merge;

import android.graphics.*;

class Effects {
  static final String[] names = {
    "Instant cut",
    "Crossfade",
    "Push left",
    "Wipe right",
    "Push up",
    "Wipe down",
    "Split",
    "Iris",
    "Blinds",
    "Zoom",
    "Checkerboard",
    "Fade through black"
  };

  static void previous(Canvas c, int k, float f, int w, int h) {
    if (k == 2) c.translate(-w * f, 0);
    if (k == 4) c.translate(0, -h * f);
  }

  static void next(Canvas c, int k, float f, int w, int h) {
    Path p = new Path();
    switch (k) {
      case 2:
        c.translate(w * (1 - f), 0);
        break;
      case 3:
        c.clipRect(0, 0, w * f, h);
        break;
      case 4:
        c.translate(0, h * (1 - f));
        break;
      case 5:
        c.clipRect(0, 0, w, h * f);
        break;
      case 6:
        c.clipRect(w * (1 - f) / 2, 0, w * (1 + f) / 2, h);
        break;
      case 7:
        p.addCircle(w / 2f, h / 2f, (float) Math.hypot(w, h) * f / 2, Path.Direction.CW);
        c.clipPath(p);
        break;
      case 8:
        for (int i = 0; i < 8; i++)
          p.addRect(w * i / 8f, 0, w * (i + f) / 8f, h, Path.Direction.CW);
        c.clipPath(p);
        break;
      case 9:
        c.scale(f, f, w / 2f, h / 2f);
        c.clipRect(0, 0, w, h);
        break;
      case 10:
        for (int i = 0; i < 8; i++)
          for (int j = 0; j < 5; j++) {
            float s = Math.min(1, Math.max(0, f * 2 - (i + j) % 2));
            p.addRect(
                w * i / 8f, h * j / 5f, w * (i + s) / 8f, h * (j + 1) / 5f, Path.Direction.CW);
          }
        c.clipPath(p);
        break;
    }
  }

  static int alpha(int k, float f) {
    return k == 1 ? (int) (255 * f) : k == 11 ? Math.max(0, (int) (510 * f - 255)) : 255;
  }
}
