package in.omkar.merge;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import java.util.Random;

class Paper extends Drawable {
  static final String[] titles = {
    "Peacock feathers",
    "Lotus pond",
    "Star charts",
    "Ocean waves",
    "Olive branches",
    "Vinyl & notes",
    "Paper planes",
    "Plain"
  };
  int kind;
  float unit;
  Paint p = new Paint(1);
  Path path = new Path();

  Paper(int which, float scale, int color, boolean sample) {
    kind = which;
    unit = scale;
    p.setColor(color);
    p.setAlpha(sample ? 106 : 37);
    p.setStrokeWidth(1.25f);
    p.setStyle(Paint.Style.STROKE);
    p.setStrokeCap(Paint.Cap.ROUND);
    p.setStrokeJoin(Paint.Join.ROUND);
  }

  public void draw(Canvas c) {
    if (kind == 7) return;
    c.save();
    c.scale(unit, unit);
    float w = getBounds().width() / unit, h = getBounds().height() / unit;
    Random r = new Random(65);
    if (kind == 3) {
      for (int y = -20; y < h + 40; y += 33)
        for (int k = 0; k < 3; k++) {
          float v = y + k * 6;
          path.reset();
          path.moveTo(-120, v);
          for (int x = -120; x < w + 100; x += 120) path.rCubicTo(40, -33, 80, 33, 120, 0);
          c.drawPath(path, p);
        }
      c.restore();
      return;
    }
    for (int row = 0; row < h / 96 + 2; row++)
      for (int col = -1; col < w / 104 + 1; col++) {
        c.save();
        c.translate(col * 104 + (row % 2) * 52 + r.nextInt(12), row * 96 + r.nextInt(11));
        c.rotate((r.nextFloat() - .5f) * (kind == 1 ? 21 : 85));
        float z = .81f + r.nextFloat() * .26f;
        c.scale(z, z);
        path.reset();
        switch (kind) {
          case 1:
            for (int a = -2; a <= 2; a++) {
              c.save();
              c.translate(0, 15);
              c.rotate(a * 29);
              path.reset();
              path.moveTo(0, 0);
              path.quadTo(-17, -16, 0, -39 + Math.abs(a) * 4);
              path.quadTo(17, -16, 0, 0);
              c.drawPath(path, p);
              c.restore();
            }
            c.drawLine(-25, 21, 25, 21, p);
            c.drawLine(-12, 26, 12, 26, p);
            c.drawCircle(0, -30, 2, p);
            break;
          case 2:
            float x = -30, y = 15;
            for (int i = 0; i < 5; i++) {
              float u = x + 12, v = r.nextInt(46) - 23;
              c.drawLine(x, y, u, v, p);
              c.drawCircle(u, v, 2.4f, p);
              x = u;
              y = v;
            }
            c.drawLine(-18, -23, -18, -13, p);
            c.drawLine(-23, -18, -13, -18, p);
            c.drawCircle(19, 25, 1, p);
            break;
          case 4:
            path.moveTo(-16, 35);
            path.quadTo(0, 13, 2, -33);
            c.drawPath(path, p);
            for (int a = 0; a < 5; a++) {
              c.save();
              c.translate(-7 + a * 2, 20 - a * 11);
              if (a % 2 == 0) c.scale(-1, 1);
              path.reset();
              path.moveTo(0, 0);
              path.quadTo(17, 0, 24, -18);
              path.quadTo(5, -20, 0, 0);
              c.drawPath(path, p);
              c.drawLine(0, 0, 17, -13, p);
              c.restore();
            }
            break;
          case 5:
            if ((row + col) % 2 == 0) {
              for (int a : new int[] {4, 10, 21, 26}) c.drawCircle(0, 0, a, p);
              c.drawArc(-17, -17, 17, 17, 210, 75, false, p);
            } else {
              c.drawOval(-24, 12, -10, 22, p);
              c.drawOval(6, 6, 20, 16, p);
              path.moveTo(-10, 17);
              path.lineTo(-10, -16);
              path.lineTo(20, -24);
              path.lineTo(20, 11);
              c.drawPath(path, p);
              c.drawLine(-10, -9, 20, -17, p);
            }
            break;
          case 6:
            path.moveTo(-31, -6);
            path.lineTo(30, -22);
            path.lineTo(9, 26);
            path.lineTo(-4, 11);
            path.lineTo(-13, 20);
            path.lineTo(-12, 4);
            path.close();
            path.moveTo(-12, 4);
            path.lineTo(30, -22);
            path.lineTo(-4, 11);
            c.drawPath(path, p);
            for (int j = 0; j < 4; j++) c.drawCircle(-21 - j * 5, 18 + j * 3, 1, p);
            break;
        }
        c.drawCircle(40, 35, 2, p);
        c.restore();
      }
    c.restore();
  }

  public void setAlpha(int a) {
    p.setAlpha(a);
  }

  public void setColorFilter(ColorFilter f) {
    p.setColorFilter(f);
  }

  public int getOpacity() {
    return PixelFormat.TRANSLUCENT;
  }
}
