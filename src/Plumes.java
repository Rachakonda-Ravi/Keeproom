package in.omkar.merge;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import java.util.Random;

final class Plumes extends Drawable {
  final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
  final Path stem = new Path(), eye = new Path(), barbs = new Path();
  final float scale;

  Plumes(float density, int shade) {
    scale = density;
    p.setColor(shade);
    p.setAlpha(35);
    p.setStyle(Paint.Style.STROKE);
    p.setStrokeCap(Paint.Cap.ROUND);
    stem.moveTo(-8, 54);
    stem.cubicTo(1, 31, 1, 3, 0, -4);
    eye.moveTo(0, 1);
    eye.cubicTo(-28, -12, -14, -37, 0, -40);
    eye.cubicTo(14, -37, 28, -12, 0, 1);
    for (int s : new int[] {-1, 1})
      for (int i = 0; i < 8; i++) {
        float y = 5 + i * 5f, r = 25 - i * .75f;
        barbs.moveTo(i > 5 ? -2 : 0, y);
        barbs.cubicTo(s * 7, y - 4, s * r, y - 9, s * r, y - 33 + i * 2);
      }
  }

  public void draw(Canvas c) {
    Random rand = new Random(42);
    p.setStrokeWidth(1.2f);
    for (int row = 0; row < getBounds().height() / scale / 112 + 2; row++)
      for (int col = -1; col < getBounds().width() / scale / 102 + 1; col++) {
        c.save();
        c.translate(
            (col * 102 + row % 2 * 51 + rand.nextInt(15)) * scale,
            (row * 112 + rand.nextInt(20)) * scale);
        c.rotate(rand.nextInt(110) - 55);
        float z = scale * (.63f + rand.nextFloat() * .3f);
        c.scale(z, z);
        c.drawPath(stem, p);
        c.drawPath(eye, p);
        c.drawPath(barbs, p);
        c.drawOval(-9, -32, 9, -9, p);
        c.drawCircle(0, -19, 5, p);
        c.drawCircle(45, 34, 2, p);
        c.drawLine(-38, -30, -30, -30, p);
        c.drawLine(-34, -34, -34, -26, p);
        c.restore();
      }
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
