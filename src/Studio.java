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

  void draw() {
    pause();
    LinearLayout root = m.box(1, m.bg), top = m.box(0, m.bar);
    m.add(root, top, -1, 56, 0);
    m.gap(top, 10);
    btn(top, "‹  Back", -2, () -> leave(false));
    TextView heading = m.label("Manual Merge   /   " + m.name(m.key), 17, m.ink);
    heading.setSingleLine();
    m.add(top, heading, 0, -2, 1);
    m.add(
        top,
        m.undoButton(() -> {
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
    m.add(body, lib, 0, -1, .25f);
    m.add(lib, m.label("Media   ·   " + library.size(), 16, m.ink), -1, 38, 0);
    ScrollView ls = new ScrollView(m);
    LinearLayout rows = m.box(1, m.bar);
    ls.addView(rows);
    m.add(lib, ls, -1, 0, 1);
    TextView help = m.label("Drag clips to reorder. Scroll the time ruler to pan.", 13, m.sub);
    help.setMaxLines(3);
    m.add(lib, help, -1, 68, 0);
    int i = 0;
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
      TextView item = m.label(x.optString("name"), 13, m.ink);
      item.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
      item.setSingleLine();
      m.add(desc, item, -1, -2, 0);
      m.add(
          desc,
          m.label((++i) + "   ·   " + (pic ? "Image" : Engine.time(x.optLong("us"))), 11, m.sub),
          -1,
          -2,
          0);
      m.add(row, desc, 0, -2, 1);
      row.setOnClickListener(v -> find(x));
      TextView plus = m.button("+", m.panel, m.accent, () -> append(x));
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
    FrameLayout preview = new FrameLayout(m);
    preview.addView(image, -1, -1);
    caption = m.label("", 17, m.ink);
    caption.setGravity(17);
    preview.addView(caption, -1, -1);
    m.add(edit, preview, -1, 0, 1);
    LinearLayout transport = m.box(0, m.bar);
    m.add(edit, transport, -1, 48, 0);
    m.gap(transport, 6);
    play = btn(transport, "▶", 54, this::toggle);
    clock = m.label("", 14, m.ink);
    m.add(transport, clock, 0, -2, 1);
    btn(transport, "−", 44, () -> zoom(.65));
    btn(transport, "＋", 44, () -> zoom(1.6));
    boolean shortScreen = m.getResources().getConfiguration().screenHeightDp < 520;
    int ht = shortScreen ? 123 : 164;
    sc = new HorizontalScrollView(m);
    sc.setFillViewport(true);
    track = new Track();
    sc.addView(track, 1, d(ht));
    m.add(edit, sc, -1, ht, 0);
    HorizontalScrollView actions = new HorizontalScrollView(m);
    LinearLayout tools = m.box(0, m.bar);
    actions.addView(tools);
    m.add(edit, actions, -1, 52, 0);
    selection = m.label("", 13, m.sub);
    m.add(tools, selection, -2, 48, 0);
    btn(tools, "‹ Move", -2, () -> move(selected - 1));
    btn(tools, "Move ›", -2, () -> move(selected + 1));
    btn(tools, "Split", -2, this::split);
    btn(tools, "Trim", -2, this::trim);
    btn(tools, "Remove", -2, this::remove);
    btn(
        tools,
        "Fit photos",
        -2,
        () -> {
          mark();
          custom = false;
          refresh();
        });
    m.setContentView(root);
    m.getWindow().getDecorView().setSystemUiVisibility(5894);
    if (Build.VERSION.SDK_INT >= 30 && m.getWindow().getInsetsController() != null)
      m.getWindow().getInsetsController().hide(WindowInsets.Type.systemBars());
    shown = "";
    refresh();
    sc.post(this::refresh);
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
    scale = Math.max(0.0000001, Math.min(.001, scale * f));
    refresh();
    follow();
  }

  void follow() {
    sc.post(() -> sc.scrollTo(Math.max(0, px(cursor) - sc.getWidth() / 3), 0));
  }

  void refresh() {
    if (m.studio != this) return;
    arrange();
    if (total() > 0 && sc.getWidth() > 0) {
      double unit = m.getResources().getDisplayMetrics().density;
      double fit = (sc.getWidth() / unit - 26) / total();
      scale = Math.max(scale, Math.min(.001, fit));
    }
    selected = Math.max(0, Math.min(selected, clips().size() - 1));
    track.getLayoutParams().width = Math.max(sc.getWidth(), px(total()) + d(42));
    track.requestLayout();
    save();
    preview();
  }

  void preview() {
    track.invalidate();
    image.invalidate();
    clock.setText(stamp(cursor) + "  /  " + Engine.time(total()));
    selection.setText(
        clips().isEmpty() ? "Timeline" : (visual ? "Photo " : "Clip ") + (selected + 1));
    play.setText(playing ? "Ⅱ" : "▶");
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

  class Track extends View {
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
      setMeasuredDimension(Math.max(sc.getWidth(), px(total()) + d(42)), getLayoutParams().height);
    }

    protected void onDraw(Canvas c) {
      int y = d(27), h = (getHeight() - y) / 2;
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
        ArrayList<JSONObject> a = pic ? photos : audio;
        long pos = 0;
        float top = y + t * h + 3, bot = top + h - 7;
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
          paint.setColor(active && drag ? m.accent : pic ? m.panel : m.bubble);
          c.drawRoundRect(left, top, right, bot, d(7), d(7), paint);
          c.save();
          c.clipRect(left, top, right, bot);
          float tx = left + d(8);
          if (pic) {
            Bitmap b = thumb(x);
            if (b != null) {
              float width = (bot - top - 8) * b.getWidth() / b.getHeight();
              c.drawBitmap(b, null, new RectF(left + 4, top + 4, left + 4 + width, bot - 4), paint);
              tx += width;
            }
          }
          paint.setColor(active && drag ? m.on() : m.ink);
          int num = 1;
          for (JSONObject lib : library) {
            if (lib.optString("id").equals(x.optString("id"))) break;
            num++;
          }
          String label = (pic ? "Photo " : "Audio ") + num;
          c.drawText(
              label + "    " + Engine.time(pic ? x.optLong("span") : length(x)),
              tx,
              top + d(19),
              paint);
          if (right - left > d(90)) {
            paint.setStrokeWidth(d(2));
            paint.setStrokeCap(Paint.Cap.ROUND);
            for (int q = 0; q < 2; q++)
              for (int r = 0; r < 3; r++)
                c.drawPoint(right - d(19) + q * d(5), (top + bot) / 2 + d((r - 1) * 5), paint);
          }
          if (!pic) {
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

    Runnable longTap =
        () -> {
          drag = true;
          getParent().requestDisallowInterceptTouchEvent(true);
          performHapticFeedback(0);
        };

    public boolean onTouchEvent(MotionEvent e) {
      float x = e.getX();
      long t = Math.max(0, Math.min(total(), us(x)));
      switch (e.getActionMasked()) {
        case 0:
          pause();
          down = x;
          drag = false;
          edge = false;
          target = -1;
          onClip = false;
          if (e.getY() > d(27)) {
            visual = e.getY() < d(27) + (getHeight() - d(27)) / 2;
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
          if (onClip && Math.abs(x - down) > d(5)) drag = true;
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
          } else if (Math.abs(x - down) > d(6)) removeCallbacks(longTap);
          return true;
        case 1:
        case 3:
          removeCallbacks(longTap);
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
