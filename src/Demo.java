package in.omkar.merge;

import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;

class Demo extends View {
  Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
  int mode, ms = 500;
  long start;

  Demo(Context c, int m) {
    super(c);
    set(m);
  }

  void set(int m) {
    mode = m;
    start = SystemClock.uptimeMillis();
    invalidate();
  }

  void slide(Canvas c, boolean second, int alpha) {
    int w = getWidth(), h = getHeight();
    p.setColor(second ? 0xff763892 : 0xff006d76);
    p.setAlpha(alpha);
    c.drawRect(0, 0, w, h, p);
    p.setColor(second ? 0xffffc4ac : 0xffa2f7dc);
    p.setAlpha(alpha);
    if (second)
      c.drawRoundRect(
          w * .5f - h * .28f, h * .22f, w * .5f + h * .28f, h * .78f, h * .1f, h * .1f, p);
    else c.drawCircle(w * .5f, h * .5f, h * .31f, p);
    p.setTextSize(h * .29f);
    p.setTextAlign(Paint.Align.CENTER);
    p.setColor(0xff212131);
    p.setAlpha(alpha);
    p.setFakeBoldText(true);
    c.drawText(second ? "B" : "A", w * .5f, h * .6f, p);
  }

  protected void onDraw(Canvas c) {
    long cycle = 1300 + ms, t = (SystemClock.uptimeMillis() - start) % (2 * cycle);
    boolean rev = t >= cycle;
    t %= cycle;
    float f = Math.max(0, Math.min(1, (t - 750) / (float) ms));
    int w = getWidth(), h = getHeight();
    c.save();
    Effects.previous(c, mode, f, w, h);
    slide(c, rev, 255);
    c.restore();
    if (mode == 0) {
      if (t >= 750) slide(c, !rev, 255);
    } else if (f > 0) {
      c.save();
      Effects.next(c, mode, f, w, h);
      if (mode == 11) c.drawColor(Color.argb((int) (255 * Math.min(1, f * 2)), 0, 0, 0));
      int layer = c.saveLayerAlpha(0, 0, w, h, Effects.alpha(mode, f));
      slide(c, !rev, 255);
      c.restoreToCount(layer);
      c.restore();
    }
    postInvalidateDelayed(50);
  }
}
