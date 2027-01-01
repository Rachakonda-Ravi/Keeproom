package in.omkar.merge;

import android.graphics.*;
import android.media.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import org.json.*;

class Studio {
  final Main m;
  final ArrayList<JSONObject> audio = new ArrayList<>(),
      photos = new ArrayList<>(),
      library = new ArrayList<>();
  final Map<String, Bitmap> thumbs = new HashMap<>();
  ArrayDeque<String> history = new ArrayDeque<>();
  long cursor;
  int selected = 0;
  boolean visual = false, custom = false, playing;
  double scale;
  String signature;
  Track track;
  HorizontalScrollView sc;
  TextView clock, play, caption, selection;
  ImageView image;
  MediaPlayer player;
  int current = -1;
  String shown = "";
  int oldOrientation;

  Studio(Main main) throws Exception {
    m = main;
    StringBuilder sig = new StringBuilder();
    for (int i = 0; i < m.list.length(); i++) {
      JSONObject x = m.list.getJSONObject(i);
      if (x.has("out")) continue;
      library.add(x);
      sig.append(x.optString("id"));
      JSONObject item = new JSONObject(x.toString());
      if (x.optString("type").equals("image")) photos.add(item);
      else audio.add(item.put("start", 0L).put("end", item.optLong("us")));
    }
    if (library.isEmpty()) throw new Exception();
    signature = sig.toString();
    String prev = m.p.getString("draft" + m.key, "");
    if (!prev.isEmpty() && signature.equals(new JSONObject(prev).optString("signature")))
      restore(prev);
    visual = audio.isEmpty();
    arrange();
    scale =
        Math.max(
            0.0000007,
            Math.min(
                .00008,
                Math.max(440, m.getResources().getConfiguration().screenWidthDp * .69)
                    / Math.max(1000000L, total())));
  }

  int d(int x) {
    return m.d(x);
  }

  long length(JSONObject x) {
    return x.optLong("end") - x.optLong("start");
  }

  long total() {
    long t = 0;
    for (JSONObject a : audio) t += length(a);
    return t;
  }

  long start(int n, boolean pic) {
    long t = 0;
    for (int i = 0; i < n; i++) t += pic ? photos.get(i).optLong("span") : length(audio.get(i));
    return t;
  }

  int locate(long t, boolean pic) {
    ArrayList<JSONObject> a = pic ? photos : audio;
    long x = 0;
    for (int i = 0; i < a.size(); i++) {
      x += pic ? a.get(i).optLong("span") : length(a.get(i));
      if (t < x) return i;
    }
    return a.size() - 1;
  }

  static void put(JSONObject x, String k, long v) {
    try {
      x.put(k, v);
    } catch (Exception e) {
      throw new RuntimeException(e);
    }
  }

  void arrange() {
    long remaining = total();
    cursor = Math.min(cursor, remaining);
    int size = photos.size();
    for (int i = 0; i < size; i++) {
      JSONObject p = photos.get(i);
      long left = size - i;
      long min = Math.min(200000, total() / size);
      long span =
          custom
              ? p.optLong("span", remaining / left)
              : size == audio.size() ? length(audio.get(i)) : remaining / left;
      span = left == 1 ? remaining : Math.max(min, Math.min(remaining - min * (left - 1), span));
      put(p, "span", span);
      remaining -= span;
    }
  }

  String state() {
    try {
      return new JSONObject()
          .put("images", new JSONArray(photos))
          .put("audio", new JSONArray(audio))
          .put("custom", custom)
          .put("signature", signature)
          .toString();
    } catch (Exception e) {
      throw new RuntimeException(e);
    }
  }

  void restore(String s) throws Exception {
    JSONObject x = new JSONObject(s);
    photos.clear();
    audio.clear();
    for (int k = 0; k < 2; k++) {
      JSONArray js = x.getJSONArray(k == 0 ? "images" : "audio");
      for (int i = 0; i < js.length(); i++) (k == 0 ? photos : audio).add(js.getJSONObject(i));
    }
    custom = x.optBoolean("custom");
  }

  void mark() {
    pause();
    if (history.size() >= 15) history.removeFirst();
    history.addLast(state());
  }

  void save() {
    m.p.edit().putString("draft" + m.key, state()).apply();
  }

  void enter() {
    oldOrientation = m.getRequestedOrientation();
    m.setRequestedOrientation(6);
    m.getWindow().setFlags(1024, 1024);
    draw();
  }

  void leave(boolean export) {
    pause();
    save();
    m.studio = null;
    m.getWindow().clearFlags(1024);
    m.getWindow().getDecorView().setSystemUiVisibility(0);
    if (Build.VERSION.SDK_INT >= 30 && m.getWindow().getInsetsController() != null)
      m.getWindow().getInsetsController().show(WindowInsets.Type.systemBars());
    m.setRequestedOrientation(oldOrientation);
    m.render();
    if (export) {
      m.p.edit().putString("plan" + m.key, state()).apply();
      m.start("manual");
    }
  }

  void export() {
    if (track.raised) {
      m.toast("Place the lifted clip or cancel first.");
      return;
    }
    if (total() < 100000) {
      m.toast("Add an audio or video clip");
      return;
    }
    boolean hasV = false, hasA = false;
    for (JSONObject a : audio) {
      if (a.optString("type").equals("video")) hasV = true;
      else hasA = true;
    }
    if (photos.isEmpty() && hasV && hasA) {
      m.toast("Add a photo to combine mixed soundtracks");
      return;
    }
    if (photos.isEmpty() && hasV)
      for (JSONObject a : audio)
        if (a.optLong("start") != 0 || a.optLong("end") != a.optLong("us")) {
          m.toast("Video-only exports require untrimmed clips");
          return;
        }
    leave(true);
  }

  TextView btn(LinearLayout b, String s, int width, Runnable go) {
    TextView t = m.button(s, m.panel, m.ink, go);
    t.setTextSize(14);
    m.add(b, t, width, 40, 0);
    m.gap(b, 6);
    return t;
  }

  Bitmap thumb(JSONObject x) {
    String id = x.optString("id");
    if (!thumbs.containsKey(id))
      try {
        thumbs.put(id, Engine.bitmap(new File(m.getFilesDir(), id), 240));
      } catch (Exception ignored) {
      }
    return thumbs.get(id);
  }

  View tool(LinearLayout row, String name, int kind, Runnable go) {
    if (kind >= 3 && !m.p.getBoolean("editorIcons", false)) return btn(row, name, -2, go);
    View icon =
        new View(m) {
          final Paint p = new Paint(1);

          protected void onDraw(Canvas c) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.95f);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setColor(m.ink);
            float z = d(23) / 24f;
            c.translate(getWidth() / 2f - 12 * z, getHeight() / 2f - 12 * z);
            c.scale(z, z);
            if (kind < 2) {
              if (kind == 1) c.scale(-1, 1, 12, 12);
              c.drawLine(4, 12, 20, 12, p);
              c.drawLine(4, 12, 11, 5, p);
              c.drawLine(4, 12, 11, 19, p);
            } else if (kind == 2) {
              c.drawLine(3, 6, 21, 6, p);
              c.drawLine(9, 3, 15, 3, p);
              Path bin = new Path();
              bin.moveTo(5, 6);
              bin.lineTo(6, 21);
              bin.lineTo(18, 21);
              bin.lineTo(19, 6);
              c.drawPath(bin, p);
              c.drawLine(10, 10, 10, 17, p);
              c.drawLine(14, 10, 14, 17, p);
            } else if (kind == 3) {
              c.drawCircle(6, 6, 3, p);
              c.drawCircle(6, 18, 3, p);
              c.drawLine(8, 8, 20, 20, p);
              c.drawLine(8, 16, 20, 4, p);
            } else if (kind == 4) {
              c.drawRoundRect(2, 6, 22, 18, 2, 2, p);
              c.drawLine(7, 3, 7, 21, p);
              c.drawLine(17, 3, 17, 21, p);
            } else {
              c.drawRoundRect(2, 4, 22, 20, 2, 2, p);
              c.drawCircle(8, 9, 1.4f, p);
              Path hill = new Path();
              hill.moveTo(3, 18);
              hill.lineTo(9, 13);
              hill.lineTo(12, 16);
              hill.lineTo(16, 11);
              hill.lineTo(21, 17);
              c.drawPath(hill, p);
            }
          }
        };
    icon.setContentDescription(name);
    icon.setTooltipText(name);
    icon.setFocusable(true);
    icon.setOnClickListener(v -> go.run());
    icon.setBackground(
        new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(m.bubble), m.round(m.panel, 22), null));
    m.add(row, icon, 44, 42, 0);
    m.gap(row, 5);
    return icon;
  }

  FrameLayout mediaPane, monitor;
  View fit, toolsBar, transportBar, liftBar;
  TextView mediaToggle, monitorToggle, parkTitle, liftButton;
  boolean compact, hideMedia, hideMonitor, tracking, swiping;
  float firstX, firstY;
  int mediaWidth, initialWidth, normalHeight;
  android.animation.ValueAnimator animator;

  void resize(int w) {
    mediaPane.getLayoutParams().width = Math.max(0, Math.min(mediaWidth, w));
    mediaPane.requestLayout();
  }

  void media(boolean closed) {
    if (animator != null) animator.cancel();
    hideMedia = closed;
    m.p.edit().putBoolean("studioMediaHidden", closed).apply();
    mediaToggle.setBackground(m.round(closed ? m.panel : m.bubble, 20));
    mediaToggle.setTextColor(closed ? m.ink : m.accent);
    animator = android.animation.ValueAnimator.ofInt(mediaPane.getWidth(), closed ? 0 : mediaWidth);
    animator.setDuration(185);
    animator.addUpdateListener(a -> resize((int) a.getAnimatedValue()));
    animator.start();
    m.handler.postDelayed(
        () -> {
          if (m.studio == this) {
            refresh();
            follow();
          }
        },
        210);
  }

  boolean swipe(MotionEvent e) {
    if (mediaPane == null || !m.p.getBoolean("swipe", true)) return false;
    int kind = e.getActionMasked();
    float x = e.getRawX(), y = e.getRawY();
    if (kind == 0) {
      int[] pos = new int[2];
      mediaPane.getLocationOnScreen(pos);
      initialWidth = mediaPane.getWidth();
      firstX = x;
      firstY = y;
      swiping = false;
      tracking =
          y >= pos[1]
              && y < pos[1] + mediaPane.getHeight()
              && x >= pos[0]
              && x < pos[0] + initialWidth + d(15);
    }
    if (!tracking) return false;
    float dx = x - firstX, dy = y - firstY;
    if (kind == 2) {
      if (!swiping && Math.abs(dy) > d(9) && Math.abs(dy) > Math.abs(dx)) {
        tracking = false;
        return false;
      }
      if (!swiping
          && Math.abs(dx) > d(12)
          && Math.abs(dx) > Math.abs(dy) * 1.4
          && (hideMedia ? dx > 0 : dx < 0)) {
        swiping = true;
        if (animator != null) animator.cancel();
        MotionEvent cancel = MotionEvent.obtain(e);
        cancel.setAction(MotionEvent.ACTION_CANCEL);
        m.getWindow().superDispatchTouchEvent(cancel);
        cancel.recycle();
      }
      if (swiping) {
        resize(initialWidth + Math.round(dx));
        return true;
      }
    }
    if (kind == 1 || kind == 3) {
      tracking = false;
      if (swiping) {
        swiping = false;
        media(kind == 3 || Math.abs(dx) < d(30) ? hideMedia : dx < 0);
        return true;
      }
    }
    return swiping;
  }

  void layout() {
    boolean has = !photos.isEmpty(), show = has && !hideMonitor;
    monitor.setVisibility(show ? View.VISIBLE : View.GONE);
    monitorToggle.setVisibility(has ? View.VISIBLE : View.GONE);
    monitorToggle.setText(show ? "Hide preview" : "Show preview");
    fit.setVisibility(has ? View.VISIBLE : View.GONE);
    liftButton.setVisibility(!visual && audio.size() > 1 ? View.VISIBLE : View.GONE);
    LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) sc.getLayoutParams();
    int desired = show ? d(normalHeight) : 0;
    if (lp.height != desired) {
      lp.height = desired;
      lp.weight = show ? 0 : 1;
      sc.setLayoutParams(lp);
    }
  }

  void parked(boolean value) {
    track.raised = value;
    play.setEnabled(!value);
    play.setAlpha(value ? .35f : 1f);
    liftBar.setVisibility(value ? 0 : 8);
    toolsBar.setVisibility(value ? 8 : 0);
    if (value) {
      parkTitle.setText(sourceName(audio.get(selected)) + " lifted   ·   Tap a gap or drag down");
    }
    track.invalidate();
  }

  void lift() {
    if (visual || audio.size() < 2 || track.raised) return;
    pause();
    track.target = -1;
    track.finger = sc.getScrollX() + sc.getWidth() * .5f;
    parked(true);
    track.performHapticFeedback(0);
  }

  SeekBar overview;
  boolean scrubbing;

  void navigate(long time) {
    pause();
    cursor = Math.max(0, Math.min(total(), time));
    if (!track.raised && !clips().isEmpty()) selected = Math.max(0, locate(cursor, visual));
    sc.scrollTo(Math.max(0, px(cursor) - sc.getWidth() / 2), 0);
    preview();
  }

  void jump() {
    pause();
    Main.Sheet s = m.new Sheet("Go to time");
    LinearLayout row = m.box(0, 0);
    m.add(s.body, row, -1, 62, 0);
    String[] units = {"Hours", "Minutes", "Seconds"};
    EditText[] value = new EditText[3];
    for (int j = 0; j < 3; j++) {
      EditText e = value[j] = new EditText(m);
      e.setHint(units[j]);
      e.setTextSize(15);
      e.setTextColor(m.ink);
      e.setHintTextColor(m.sub);
      e.setSingleLine();
      e.setInputType(j == 2 ? 8194 : 2);
      e.setGravity(17);
      e.setBackground(m.round(m.panel, 14));
      m.add(row, e, 0, 48, 1);
      m.gap(row, 5);
    }
    TextView note =
        m.label("From 0:00 to " + stamp(total()) + "   ·   Empty fields count as zero", 13, m.sub);
    m.add(s.body, note, -1, 48, 0);
    m.add(
        s.wrap,
        m.button(
            "Go",
            m.accent,
            m.on(),
            () -> {
              try {
                double[] parts = new double[3];
                for (int i = 0; i < 3; i++) {
                  String str = value[i].getText().toString().trim().replace(',', '.');
                  parts[i] = str.isEmpty() ? 0 : Double.parseDouble(str);
                }
                double time = parts[0] * 3600 + parts[1] * 60 + parts[2];
                if (!Double.isFinite(time)
                    || parts[0] < 0
                    || parts[1] < 0
                    || parts[2] < 0
                    || parts[2] >= 60
                    || time * 1000000 > total()) throw new NumberFormatException();
                s.dialog.dismiss();
                navigate(Math.round(time * 1000000));
              } catch (Exception ex) {
                note.setText("Enter a time within the project. Seconds must be below 60.");
              }
            }),
        -1,
        46,
        0);
    s.show();
  }

  void skip(LinearLayout row, boolean end) {
    View b =
        new View(m) {
          final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);

          protected void onDraw(Canvas c) {
            float unit = d(22) / 24f;
            c.translate(getWidth() / 2f - unit * 12, getHeight() / 2f - unit * 12);
            c.scale(unit, unit);
            if (end) c.scale(-1, 1, 12, 12);
            pen.setColor(m.ink);
            c.drawRoundRect(4, 4, 6.5f, 20, 1, 1, pen);
            Path tri = new Path();
            tri.moveTo(8, 12);
            tri.lineTo(19, 4.5f);
            tri.lineTo(19, 19.5f);
            tri.close();
            c.drawPath(tri, pen);
          }
        };
    b.setFocusable(true);
    b.setContentDescription(end ? "Jump to end" : "Jump to start");
    b.setTooltipText(b.getContentDescription());
    b.setOnClickListener(v -> navigate(end ? total() : 0));
    m.add(row, b, compact ? 36 : 44, 42, 0);
  }

  void timelineNav(LinearLayout bar) {
    clock = m.label("", compact ? 12 : 14, m.ink);
    clock.setPadding(d(2), 0, d(2), 0);
    clock.setGravity(17);
    clock.setMaxLines(compact ? 2 : 1);
    clock.setTextSize(compact ? 12 : 14);
    clock.setOnClickListener(v -> jump());
    clock.setTooltipText("Go to time");
    clock.setAutoSizeTextTypeUniformWithConfiguration(
        9, compact ? 12 : 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
    m.add(bar, clock, compact ? 82 : 172, 42, 0);
    skip(bar, false);
    overview = new SeekBar(m);
    overview.setMax(1000000);
    overview.setContentDescription("Seek through the whole project");
    overview.setProgressTintList(android.content.res.ColorStateList.valueOf(m.accent));
    overview.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(m.sub));
    overview.setThumbTintList(android.content.res.ColorStateList.valueOf(m.accent));
    overview.setOnSeekBarChangeListener(
        new SeekBar.OnSeekBarChangeListener() {
          public void onStartTrackingTouch(SeekBar b) {
            scrubbing = true;
            pause();
          }

          public void onStopTrackingTouch(SeekBar b) {
            scrubbing = false;
            preview();
          }

          public void onProgressChanged(SeekBar b, int n, boolean user) {
            if (user) navigate(Math.round(total() * (double) n / b.getMax()));
          }
        });
    m.add(bar, overview, 0, 44, 1);
    skip(bar, true);
  }

  void draw() {
    if (animator != null) animator.cancel();
    tracking = swiping = false;
    compact = m.getResources().getConfiguration().screenHeightDp < 460;
    hideMedia = m.p.getBoolean("studioMediaHidden", compact);
    hideMonitor = m.p.getBoolean("studioPreviewHidden", false);
    pause();
    LinearLayout root = m.box(1, m.bg), top = m.box(0, m.bar);
    m.add(root, top, -1, compact ? 46 : 56, 0);
    m.gap(top, 10);
    btn(top, "‹  Back", -2, () -> leave(false));
    mediaToggle = btn(top, "Media", -2, () -> media(!hideMedia));
    mediaToggle.setBackground(m.round(hideMedia ? m.panel : m.bubble, 20));
    mediaToggle.setTextColor(hideMedia ? m.ink : m.accent);
    TextView heading = m.label((compact ? "" : "Manual Merge   /   ") + m.name(m.key), 17, m.ink);
    heading.setSingleLine();
    m.add(top, heading, 0, -2, 1);
    monitorToggle =
        btn(
            top,
            "Hide preview",
            -2,
            () -> {
              hideMonitor = !hideMonitor;
              m.p.edit().putBoolean("studioPreviewHidden", hideMonitor).apply();
              layout();
              preview();
            });
    m.add(
        top,
        m.undoButton(() -> {
          if (track.raised) {
            track.cancelLift();
            return;
          }
          if (history.isEmpty()) {
            m.toast("No edits yet");
            return;
          }
          pause();
          try {
            restore(history.removeLast());
            selected = 0;
            visual = audio.isEmpty();
            refresh();
          } catch (Exception ignored) {
          }
        }),
        44,
        44,
        0);
    m.gap(top, 6);
    btn(top, "Export   ›", 106, this::export).setBackground(m.round(m.accent, 20));
    ((TextView) top.getChildAt(top.getChildCount() - 2)).setTextColor(m.on());
    LinearLayout body = m.box(0, m.bg);
    m.add(root, body, -1, 0, 1);
    LinearLayout lib = m.box(1, m.bar);
    mediaPane = new FrameLayout(m);
    int drawer =
        Math.min(340, Math.max(242, m.getResources().getConfiguration().screenWidthDp / 4));
    mediaWidth = d(drawer);
    mediaPane.addView(lib, new FrameLayout.LayoutParams(mediaWidth, -1));
    m.add(body, mediaPane, hideMedia ? 0 : drawer, -1, 0);
    m.add(lib, m.label("Media   ·   " + library.size(), 16, m.ink), -1, 38, 0);
    ScrollView ls = new ScrollView(m);
    LinearLayout rows = m.box(1, m.bar);
    ls.addView(rows);
    m.add(lib, ls, -1, 0, 1);
    TextView help = m.label("Lift audio to move it. Swipe left to hide media.", 13, m.sub);
    help.setMaxLines(3);
    if (!compact) m.add(lib, help, -1, 68, 0);
    for (JSONObject x : library) {
      LinearLayout row = m.box(0, 0);
      m.add(rows, row, -1, 58, 0);
      m.gap(row, 8);
      boolean pic = x.optString("type").equals("image");
      if (pic) {
        ImageView im = new ImageView(m);
        im.setImageBitmap(thumb(x));
        m.add(row, im, 52, 46, 0);
      } else
        m.add(
            row, m.label(x.optString("type").equals("video") ? "▷" : "♫", 24, m.accent), 52, 48, 0);
      LinearLayout desc = m.box(1, 0);
      String label = sourceName(x);
      TextView item = m.label(label, 15, m.ink);
      item.setTypeface(Typeface.DEFAULT_BOLD);
      item.setPadding(d(8), 0, 0, 0);
      item.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
      item.setSingleLine();
      m.add(desc, item, -1, -2, 0);
      m.add(
          desc,
          m.label(
              m.p.getBoolean("editorNames", false)
                  ? x.optString("name")
                  : (pic ? "Image" : Engine.time(x.optLong("us"))),
              12,
              m.sub),
          -1,
          -2,
          0);
      TextView detail = (TextView) desc.getChildAt(1);
      detail.setSingleLine();
      detail.setPadding(d(8), d(2), 0, 0);
      detail.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
      m.add(row, desc, 0, -2, 1);
      row.setOnClickListener(v -> {
        if (!track.raised) find(x);
      });
      TextView plus =
          m.button(
              "+",
              m.panel,
              m.accent,
              () -> {
                if (!track.raised) append(x);
              });
      plus.setPadding(0, 0, 0, 0);
      plus.setTextSize(19);
      m.add(row, plus, 34, 34, 0);
      m.gap(row, 7);
    }
    LinearLayout edit = m.box(1, m.bg);
    m.add(body, edit, 0, -1, .75f);
    image =
        new ImageView(m) {
          protected void onDraw(Canvas c) {
            int i = locate(cursor, true);
            int fx = m.p.getInt("effect" + m.key, 0);
            if (i <= 0 || fx == 0) {
              super.onDraw(c);
              return;
            }
            long elapsed = cursor - start(i, true),
                span = Math.min(Output.ms(m.p, m.key) * 1000L, photos.get(i).optLong("span") / 2);
            if (elapsed >= span || span <= 0) {
              super.onDraw(c);
              return;
            }
            float f = (1 + (int) (elapsed * 5 / span)) / 6f;
            Bitmap prior = thumb(photos.get(i - 1));
            if (prior == null) {
              super.onDraw(c);
              return;
            }
            int w = getWidth(), h = getHeight();
            float scale = Math.min((float) w / prior.getWidth(), (float) h / prior.getHeight());
            float dx = prior.getWidth() * scale / 2, dy = prior.getHeight() * scale / 2;
            c.save();
            Effects.previous(c, fx, f, w, h);
            c.drawBitmap(
                prior,
                null,
                new RectF(w / 2f - dx, h / 2f - dy, w / 2f + dx, h / 2f + dy),
                new Paint(Paint.FILTER_BITMAP_FLAG));
            c.restore();
            c.save();
            Effects.next(c, fx, f, w, h);
            if (fx == 11) c.drawColor(Color.argb((int) (255 * Math.min(1, f * 2)), 0, 0, 0));
            int layer = c.saveLayerAlpha(0, 0, w, h, Effects.alpha(fx, f));
            c.drawColor(Color.BLACK);
            super.onDraw(c);
            c.restoreToCount(layer);
            c.restore();
          }
        };
    image.setScaleType(ImageView.ScaleType.FIT_CENTER);
    image.setBackgroundColor(photos.isEmpty() ? m.bg : Color.BLACK);
    FrameLayout preview = monitor = new FrameLayout(m);
    preview.addView(image, -1, -1);
    caption = m.label("", 17, m.ink);
    caption.setGravity(17);
    preview.addView(caption, -1, -1);
    m.add(edit, preview, -1, 0, 1);
    LinearLayout transport = m.box(0, m.bar);
    transportBar = transport;
    m.add(edit, transport, -1, compact ? 44 : 48, 0);
    m.gap(transport, 6);
    play = btn(transport, "▶", compact ? 42 : 54, this::toggle);
    timelineNav(transport);
    btn(transport, "−", 44, () -> zoom(.65));
    btn(transport, "＋", 44, () -> zoom(1.6));
    LinearLayout lifted = m.box(0, m.bar);
    liftBar = lifted;

    parkTitle = m.label("", 14, m.accent);
    m.add(lifted, parkTitle, 0, -1, 1);
    btn(lifted, "Cancel", -2, () -> track.cancelLift());
    lifted.setVisibility(8);
    int ht = normalHeight = compact ? 111 : 164;
    sc = new HorizontalScrollView(m);
    sc.setFillViewport(true);
    track = new Track();
    sc.addView(track, 1, -1);
    m.add(edit, sc, -1, ht, 0);
    HorizontalScrollView actions = new HorizontalScrollView(m);
    LinearLayout tools = m.box(0, m.bar);
    actions.addView(tools);
    toolsBar = actions;
    m.add(edit, actions, -1, compact ? 46 : 52, 0);
    m.add(edit, lifted, -1, compact ? 46 : 52, 0);
    selection = m.label("", 13, m.sub);
    if (!compact) m.add(tools, selection, -2, 48, 0);
    m.gap(tools, 5);
    tool(tools, "Move left", 0, () -> move(selected - 1));
    tool(tools, "Move right", 1, () -> move(selected + 1));
    liftButton = btn(tools, "Lift", -2, this::lift);
    tool(tools, "Split", 3, this::split);
    tool(tools, "Trim", 4, this::trim);
    tool(tools, "Remove", 2, this::remove);
    fit =
        tool(
            tools,
            "Fit photos",
            5,
            () -> {
              mark();
              custom = false;
              refresh();
            });
    root.setOnApplyWindowInsetsListener((v, insets) -> {
      v.setPadding(
          insets.getSystemWindowInsetLeft(),
          insets.getSystemWindowInsetTop(),
          insets.getSystemWindowInsetRight(),
          insets.getSystemWindowInsetBottom());
      return insets;
    });
    m.setContentView(root);
    immersive();
    root.postDelayed(
        () -> {
          if (m.studio == this && root.isAttachedToWindow() && root.hasWindowFocus()) immersive();
        },
        600);
    shown = "";
    refresh();
    sc.post(this::refresh);
  }

  void immersive() {
    m.getWindow().getDecorView().setSystemUiVisibility(5894);
    if (Build.VERSION.SDK_INT >= 30 && m.getWindow().getInsetsController() != null) {
      m.getWindow()
          .getInsetsController()
          .setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
      m.getWindow().getInsetsController().hide(WindowInsets.Type.systemBars());
    }
  }

  void find(JSONObject x) {
    boolean pic = x.optString("type").equals("image");
    ArrayList<JSONObject> a = pic ? photos : audio;
    for (int i = 0; i < a.size(); i++)
      if (a.get(i).optString("id").equals(x.optString("id"))) {
        pause();
        visual = pic;
        selected = i;
        cursor = start(i, pic);
        refresh();
        follow();
        return;
      }
    m.toast("Tap + to put this clip on the timeline");
  }

  void append(JSONObject x) {
    mark();
    try {
      JSONObject copy = new JSONObject(x.toString());
      visual = x.optString("type").equals("image");
      if (!visual) copy.put("start", 0).put("end", copy.optLong("us"));
      else custom = false;
      clips().add(copy);
      selected = clips().size() - 1;
      arrange();
      cursor = start(selected, visual);
      refresh();
      follow();
    } catch (Exception ignored) {
    }
  }

  ArrayList<JSONObject> clips() {
    return visual ? photos : audio;
  }

  void remove() {
    if (clips().isEmpty()) return;
    mark();
    clips().remove(selected);
    if (visual) custom = false;
    if (clips().isEmpty()) visual = !visual;
    selected = 0;
    refresh();
  }

  void move(int to) {
    if (to < 0 || to >= clips().size() || to == selected) return;
    mark();
    JSONObject a = clips().remove(selected);
    clips().add(to, a);
    selected = to;
    arrange();
    cursor = start(selected, visual);
    refresh();
    follow();
  }

  void split() {
    if (visual || audio.isEmpty()) {
      m.toast("Select the audio track to split");
      return;
    }
    int i = locate(cursor, false);
    JSONObject a = audio.get(i);
    long pos = cursor - start(i, false);
    if (pos < 100000 || length(a) - pos < 100000) {
      m.toast("Tap inside a clip to set the split point");
      return;
    }
    try {
      mark();
      JSONObject b = new JSONObject(a.toString());
      long cut = a.optLong("start") + pos;
      put(a, "end", cut);
      put(b, "start", cut);
      audio.add(i + 1, b);
      selected = i + 1;
      custom = true;
      refresh();
    } catch (Exception ignored) {
    }
  }

  void trim() {
    if (clips().isEmpty()) return;
    pause();
    JSONObject x = clips().get(selected);
    if (visual) {
      m.toast("Drag the right edge between photos to change their duration");
      return;
    }
    long full = x.optLong("us");
    Main.Sheet sheet = m.new Sheet("Trim audio");
    SeekBar l = new SeekBar(m), r = new SeekBar(m);
    TextView from = m.label("", 16, m.ink), to = m.label("", 16, m.ink);
    for (SeekBar s : new SeekBar[] {l, r}) {
      s.setMax((int) (full / 1000));
      s.setProgress((int) (x.optLong(s == l ? "start" : "end") / 1000));
      m.add(sheet.body, s == l ? from : to, -1, 36, 0);
      m.add(sheet.body, s, -1, 52, 0);
      s.setOnSeekBarChangeListener(
          new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar b, int p, boolean u) {
              from.setText("In     " + stamp(l.getProgress() * 1000L));
              to.setText("Out   " + stamp(r.getProgress() * 1000L));
            }

            public void onStartTrackingTouch(SeekBar b) {}

            public void onStopTrackingTouch(SeekBar b) {}
          });
    }
    from.setText("In     " + stamp(x.optLong("start")));
    to.setText("Out   " + stamp(x.optLong("end")));
    sheet.action(
        "Apply trim",
        () -> {
          if (r.getProgress() - l.getProgress() < 100) {
            m.toast("Keep at least 0.1 seconds");
            return;
          }
          mark();
          put(x, "start", l.getProgress() * 1000L);
          put(x, "end", r.getProgress() * 1000L);
          cursor = start(selected, false);
          refresh();
        });
    sheet.show();
  }

  String stamp(long t) {
    return Engine.time(t) + String.format(Locale.US, ".%01d", t / 100000 % 10);
  }

  int px(long us) {
    return (int) (us * scale * m.getResources().getDisplayMetrics().density);
  }

  long us(float px) {
    return (long) (px / scale / m.getResources().getDisplayMetrics().density);
  }

  void zoom(double f) {
    scale = Math.max(0.000000001, Math.min(.001, scale * f));
    refresh();
    follow();
  }

  void follow() {
    sc.post(() -> sc.scrollTo(Math.max(0, px(cursor) - sc.getWidth() / 3), 0));
  }

  void refresh() {
    if (m.studio != this) return;
    layout();
    arrange();
    if (total() > 0 && sc.getWidth() > 0) {
      double unit = m.getResources().getDisplayMetrics().density;
      double fit = (sc.getWidth() / unit - 26) / total();
      scale = Math.min(8000000.0 / (unit * total()), Math.max(scale, Math.min(.001, fit)));
    }
    selected = Math.max(0, Math.min(selected, clips().size() - 1));
    track.getLayoutParams().width = Math.max(sc.getWidth(), px(total()) + d(42));
    track.requestLayout();
    save();
    preview();
  }

  void preview() {
    track.invalidate();
    if (!scrubbing)
      overview.setProgress((int) Math.round(cursor * 1000000.0 / Math.max(1L, total())));
    liftButton.setVisibility(!visual && audio.size() > 1 ? 0 : 8);
    image.invalidate();
    String currentTime = stamp(cursor);
    String endTime = Engine.time(total());
    if (compact) {
      android.text.SpannableString times =
          new android.text.SpannableString(currentTime + "\n" + endTime);
      times.setSpan(
          new android.text.style.ForegroundColorSpan(m.sub),
          currentTime.length() + 1,
          times.length(),
          33);
      times.setSpan(
          new android.text.style.RelativeSizeSpan(.87f),
          currentTime.length() + 1,
          times.length(),
          33);
      clock.setText(times);
    } else clock.setText(currentTime + "  /  " + endTime);
    clock.setContentDescription("Go to time. " + currentTime + " of " + endTime);
    selection.setText(clips().isEmpty() ? "Timeline" : sourceName(clips().get(selected)));
    play.setText(playing ? "Ⅱ" : "▶");
    if (monitor.getVisibility() != 0 || scrubbing) return;
    int i = locate(cursor, true);
    if (i >= 0) {
      JSONObject x = photos.get(i);
      if (!shown.equals(x.optString("id"))) {
        shown = x.optString("id");
        try {
          image.setImageBitmap(Engine.bitmap(new File(m.getFilesDir(), shown), 960));
        } catch (Exception ignored) {
        }
      }
      caption.setText("");
    } else {
      image.setImageDrawable(null);
      shown = "";
      int a = locate(cursor, false);
      caption.setText(
          a < 0
              ? "Tap + to add media"
              : "♫    "
                  + audio.get(a).optString("name")
                  + "\n"
                  + stamp(cursor - start(a, false))
                  + "   /   "
                  + stamp(length(audio.get(a))));
    }
  }

  void pause() {
    playing = false;
    m.handler.removeCallbacks(pulse);
    if (player != null) {
      player.release();
      player = null;
    }
    if (play != null) play.setText("▶");
  }

  void toggle() {
    if (playing) {
      pause();
      return;
    }
    if (audio.isEmpty()) return;
    if (cursor >= total()) cursor = 0;
    begin();
  }

  void begin() {
    pause();
    current = locate(cursor, false);
    if (current < 0) return;
    JSONObject x = audio.get(current);
    try {
      player = new MediaPlayer();
      player.setDataSource(new File(m.getFilesDir(), x.optString("id")).getPath());
      player.prepare();
      player.seekTo(
          (x.optLong("start") + cursor - start(current, false)) / 1000, MediaPlayer.SEEK_CLOSEST);
      player.setOnCompletionListener(v -> advance());
      player.start();
      playing = true;
      m.handler.postDelayed(pulse, 60);
    } catch (Exception e) {
      pause();
      m.toast("Audio preview unavailable");
    }
  }

  void advance() {
    pause();
    cursor = start(current + 1, false);
    if (current + 1 < audio.size()) begin();
    else preview();
  }

  Runnable pulse =
      new Runnable() {
        public void run() {
          if (!playing || player == null) return;
          JSONObject x = audio.get(current);
          long pos = player.getCurrentPosition() * 1000L;
          if (pos >= x.optLong("end")) {
            advance();
            return;
          }
          cursor = start(current, false) + Math.max(0, pos - x.optLong("start"));
          preview();
          if (px(cursor) > sc.getScrollX() + sc.getWidth()) follow();
          m.handler.postDelayed(this, 60);
        }
      };

  String sourceName(JSONObject clip) {
    int n = 1;
    for (JSONObject x : library) {
      if (x.optString("id").equals(clip.optString("id"))) break;
      n++;
    }
    String type = clip.optString("type");
    return (type.equals("image") ? "Photo " : type.equals("video") ? "Video " : "Audio ") + n;
  }

  class Track extends View {
    boolean raised, carrying, panning;
    float downY, rawDown, screenX;
    int originalScroll;

    void cancelLift() {
      removeCallbacks(autoScroll);
      carrying = false;
      target = -1;
      parked(false);
      refresh();
    }

    int lane() {
      return photos.isEmpty() && !raised ? d(27) : d(27) + (getHeight() - d(27)) / 2;
    }

    int slot(float x) {
      int at = 0;
      long pos = 0;
      for (int j = 0; j < audio.size(); j++) {
        long len = length(audio.get(j));
        if (x < px(pos + len / 2)) break;
        if (j != selected) at++;
        pos += len;
      }
      return Math.max(0, Math.min(at, audio.size() - 1));
    }

    int marker() {
      int boundary = target > selected ? target + 1 : target;
      return px(start(boundary, false));
    }

    Runnable autoScroll =
        new Runnable() {
          public void run() {
            if (!raised || !carrying || track != Track.this || m.studio != Studio.this) return;
            int dir = screenX < d(32) ? -1 : screenX > sc.getWidth() - d(32) ? 1 : 0;
            if (dir != 0) {
              sc.scrollBy(dir * d(5), 0);
              finger = sc.getScrollX() + screenX;
              target = slot(finger);
              invalidate();
            }
            postOnAnimation(this);
          }
        };

    void carry(float x) {
      finger = x;
      screenX = x - sc.getScrollX();
      target = slot(x);
      if (!carrying) {
        carrying = true;
        postOnAnimation(autoScroll);
      }
      invalidate();
    }

    void drop(float x) {
      int dest = slot(x);
      cancelLift();
      move(dest);
      performHapticFeedback(0);
    }

    Paint paint = new Paint(1);
    float down;
    boolean edge, drag, onClip;
    float finger;
    long initial, bound;
    int target = -1;

    Track() {
      super(m);
      setBackgroundColor(m.bg);
      setWillNotDraw(false);
    }

    protected void onMeasure(int w, int h) {
      setMeasuredDimension(Math.max(sc.getWidth(), px(total()) + d(42)), MeasureSpec.getSize(h));
    }

    protected void onDraw(Canvas c) {
      int y = d(27), h = (getHeight() - y) / (photos.isEmpty() && !raised ? 1 : 2);
      paint.setTextSize(d(11));
      paint.setColor(m.sub);
      int step = d(98);
      for (int x = sc.getScrollX() / step * step;
          x < sc.getScrollX() + sc.getWidth() + step && x <= px(total());
          x += step) {
        c.drawText(Engine.time(us(x)), x + 4, d(17), paint);
        c.drawLine(x, y - 8, x, y, paint);
      }
      for (int t = 0; t < 2; t++) {
        boolean pic = t == 0;
        if (pic && (photos.isEmpty() || raised)) continue;
        ArrayList<JSONObject> a = pic ? photos : audio;
        long pos = 0;
        float top = (pic ? y : lane()) + 3, bot = top + h - 7;
        if (a.isEmpty()) {
          paint.setColor(m.sub);
          c.drawText(pic ? "Photos" : "Audio", sc.getScrollX() + d(15), top + d(23), paint);
        }
        for (int j = 0; j < a.size(); j++) {
          JSONObject x = a.get(j);
          int left = px(pos);
          pos += pic ? x.optLong("span") : length(x);
          int right = px(pos) - 2;
          if (right < sc.getScrollX() || left > sc.getScrollX() + sc.getWidth()) continue;
          boolean active = visual == pic && selected == j;
          if (active && raised) {
            paint.setColor(m.panel);
            paint.setAlpha(85);
            c.drawRoundRect(left, top, right, bot, d(6), d(6), paint);
            paint.setAlpha(255);
            continue;
          }
          paint.setColor(active && drag ? m.accent : pic ? m.panel : m.bubble);
          c.drawRoundRect(left, top, right, bot, d(7), d(7), paint);
          c.save();
          c.clipRect(left, top, right, bot);
          float tx = Math.max(left, sc.getScrollX()) + d(8);
          if (pic) {
            Bitmap b = thumb(x);
            if (b != null) {
              float width =
                  Math.min(
                      (bot - top - 8) * b.getWidth() / b.getHeight(),
                      Math.max(0, (right - left) * .46f));
              float hh = width * b.getHeight() / b.getWidth();
              c.drawBitmap(
                  b,
                  null,
                  new RectF(left + 4, (top + bot - hh) / 2, left + 4 + width, (top + bot + hh) / 2),
                  paint);
              tx += width;
            }
          }
          paint.setColor(active && drag ? m.on() : m.ink);
          String label = sourceName(x);
          if (right - tx < paint.measureText(label) + d(5)) {
            tx = left + d(5);
            paint.setColor(pic ? m.panel : m.bubble);
            c.drawRect(left, top, right, top + d(21), paint);
            paint.setColor(m.ink);
          }
          c.drawText(label, tx, top + d(16), paint);
          if (bot - top > d(36))
            c.drawText(Engine.time(pic ? x.optLong("span") : length(x)), tx, top + d(30), paint);
          if (right - left > d(135)) {
            paint.setStrokeWidth(d(2));
            paint.setStrokeCap(Paint.Cap.ROUND);
            for (int q = 0; q < 2; q++)
              for (int r = 0; r < 3; r++)
                c.drawPoint(right - d(19) + q * d(5), (top + bot) / 2 + d((r - 1) * 5), paint);
          }
          if (!pic && bot - top > d(46)) {
            paint.setColor(m.accent);
            for (float q = Math.max(tx, sc.getScrollX());
                q < Math.min(right - d(5), sc.getScrollX() + sc.getWidth());
                q += d(5)) c.drawRect(q, bot - d(11), q + d(2), bot - d(7), paint);
          }
          c.restore();
          if (active) {
            paint.setColor(m.accent);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(d(2));
            c.drawRoundRect(left + 2, top + 2, right - 2, bot - 2, d(7), d(7), paint);
            paint.setStyle(Paint.Style.FILL);
            c.drawRect(right - d(6), top + 6, right, bot - 6, paint);
          }
          if (drag && target == j && visual == pic) {
            paint.setColor(0xffffa478);
            int line = j > selected ? right - d(4) : left;
            c.drawRect(line, top, line + d(4), bot, paint);
          }
        }
      }
      if (raised && !audio.isEmpty()) {
        int left = sc.getScrollX(), w = sc.getWidth(), top = d(28), bottom = lane() - d(3);
        paint.setColor(m.panel);
        c.drawRoundRect(left + d(4), top, left + w - d(4), bottom, d(8), d(8), paint);
        float center = carrying ? finger : left + w / 2f;
        String text =
            sourceName(audio.get(selected))
                + (target >= 0 ? "   →   " + (target + 1) : "   ·   Lifted");
        float half = paint.measureText(text) / 2 + d(18);
        center = Math.max(left + half, Math.min(left + w - half, center));
        float mid = (top + bottom) / 2f, hh = Math.min(d(21), (bottom - top) / 2f);
        paint.setColor(m.accent);
        c.drawRoundRect(center - half, mid - hh, center + half, mid + hh, d(10), d(10), paint);
        paint.setColor(m.on());
        c.drawText(text, center - half + d(18), mid + d(4), paint);
        if (target >= 0) {
          float x = Math.max(left + d(3), Math.min(left + w - d(3), marker()));
          paint.setColor(0xffff935b);
          c.drawRect(x - d(2), bottom, x + d(2), getHeight(), paint);
          c.drawCircle(x, bottom, d(5), paint);
        }
        return;
      }
      if (drag && target >= 0) {
        paint.setColor(m.accent);
        float fx = Math.min(getWidth() - d(104), Math.max(0, finger - d(50)));
        c.drawRoundRect(fx, 0, fx + d(104), d(26), d(12), d(12), paint);
        paint.setColor(m.on());
        c.drawText("Move to " + (target + 1), fx + d(13), d(17), paint);
        return;
      }
      paint.setColor(0xffff775d);
      int x = px(cursor);
      c.drawRect(x, 0, x + d(2), getHeight(), paint);
      c.drawCircle(x, 7, d(5), paint);
    }

    public boolean onTouchEvent(MotionEvent e) {
      float x = e.getX();
      long t = Math.max(0, Math.min(total(), us(x)));
      int action = e.getActionMasked();
      float y = e.getY();
      if (action == 0) {
        downY = y;
        rawDown = e.getRawX();
        originalScroll = sc.getScrollX();
        panning = false;
      }
      float dx = e.getRawX() - rawDown;
      if (raised) {
        if (action == 0) {
          getParent().requestDisallowInterceptTouchEvent(true);
          if (y >= d(27) && y < lane()) carry(x);
        }
        if (action == 2) {
          if (carrying) carry(x);
          else if (Math.abs(dx) > d(6)) {
            panning = true;
            sc.scrollTo(originalScroll - (int) dx, 0);
            target = -1;
            invalidate();
          }
        }
        if (action == 1 || action == 3) {
          boolean place =
              action == 1
                  && y >= lane()
                  && y <= getHeight()
                  && !panning
                  && x >= 0
                  && x <= px(total()) + d(40);
          carrying = false;
          removeCallbacks(autoScroll);
          getParent().requestDisallowInterceptTouchEvent(false);
          if (place) drop(x);
          else {
            target = -1;
            invalidate();
          }
          onClip = false;
          drag = false;
        }
        return true;
      }
      switch (e.getActionMasked()) {
        case 0:
          pause();
          down = x;
          drag = false;
          edge = false;
          target = -1;
          onClip = false;
          if (e.getY() > d(27)) {
            visual = !photos.isEmpty() && e.getY() < lane();
            selected = locate(t, visual);
            if (selected < 0) {
              selected = 0;
              return true;
            }
            if (visual) {
              for (int n = 0; n < photos.size() - 1; n++) {
                long at = start(n + 1, true);
                if (Math.abs(px(at) - x) < d(10)) {
                  selected = n;
                  edge = true;
                  initial = start(n, true);
                  bound = start(n + 2, true);
                  mark();
                  custom = true;
                  getParent().requestDisallowInterceptTouchEvent(true);
                  break;
                }
              }
            }
            if (!edge && x <= px(total())) {
              onClip = true;
              getParent().requestDisallowInterceptTouchEvent(true);
            }
          }
          cursor = t;
          preview();
          return true;
        case 2:
          if (onClip && !visual) {
            if (!panning
                && audio.size() > 1
                && downY - y > d(14)
                && downY - y > Math.abs(dx) * .65) {
              lift();
              carry(x);
              return true;
            }
            if (Math.abs(dx) > d(9)) panning = true;
            if (panning) sc.scrollTo(originalScroll - (int) dx, 0);
            return true;
          }
          if (onClip && visual && Math.abs(x - down) > d(12)) drag = true;
          if (edge) {
            long z = Math.min(bound - 150000, Math.max(initial + 150000, t));
            if (bound - initial > 300000) {
              put(photos.get(selected), "span", z - initial);
              put(photos.get(selected + 1), "span", bound - z);
              cursor = z;
              preview();
            }
          } else if (drag) {
            finger = x;
            target = locate(t, visual);
            if (x - sc.getScrollX() > sc.getWidth() - d(26)) sc.scrollBy(d(12), 0);
            if (x - sc.getScrollX() < d(26)) sc.scrollBy(-d(12), 0);
            invalidate();
          }
          return true;
        case 1:
        case 3:
          if (drag && target >= 0 && e.getActionMasked() == 1) {
            int to = locate(t, visual);
            move(to);
            performHapticFeedback(0);
            refresh();
          }
          drag = false;
          edge = false;
          getParent().requestDisallowInterceptTouchEvent(false);
          save();
          invalidate();
          return true;
      }
      return true;
    }
  }
}
