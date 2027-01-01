package in.omkar.merge;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import org.json.*;

public class Main extends Activity {
  SharedPreferences p;
  String key;
  JSONArray list, rooms;
  int bg, bar, panel, ink, sub, accent, bubble, seen;
  int[] colors = new int[26];
  LinearLayout root, chat;
  ScrollView scroll;
  TextView info;
  Handler handler = new Handler(Looper.getMainLooper());
  File saving;

  int d(int n) {
    return Math.round(n * getResources().getDisplayMetrics().density);
  }

  LinearLayout box(int orientation, int color) {
    LinearLayout b = new LinearLayout(this);
    b.setOrientation(orientation);
    b.setBackgroundColor(color);
    b.setGravity(Gravity.CENTER_VERTICAL);
    return b;
  }

  void add(LinearLayout b, View v, int w, int h, float wt) {
    b.addView(v, new LinearLayout.LayoutParams(w > 0 ? d(w) : w, h > 0 ? d(h) : h, wt));
  }

  GradientDrawable round(int c, int r) {
    GradientDrawable g = new GradientDrawable();
    g.setColor(c);
    g.setCornerRadius(d(r));
    return g;
  }

  TextView label(String s, int size, int color) {
    TextView t = new TextView(this);
    t.setText(s);
    t.setTextSize(size);
    t.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
    t.setTextColor(color);
    t.setGravity(16);
    t.setPadding(d(10), d(5), d(10), d(5));
    t.setIncludeFontPadding(false);
    t.setMaxLines(2);
    t.setEllipsize(android.text.TextUtils.TruncateAt.END);
    return t;
  }

  TextView button(String s, int fill, int text, Runnable r) {
    TextView t = label(s, 15, text);
    t.setTypeface(Typeface.DEFAULT_BOLD);
    t.setGravity(17);
    t.setBackground(round(fill, 26));
    t.setOnClickListener(v -> r.run());
    return t;
  }

  void gap(LinearLayout b, int w) {
    add(b, new View(this), w, 1, 0);
  }

  void toast(String s) {
    Toast.makeText(this, s, Toast.LENGTH_LONG).show();
  }

  String name(String id) {
    return p.getString("name" + id, "");
  }

  Updates updates;
  boolean resumed;

  public void onCreate(Bundle b) {
    super.onCreate(b);
    p = getSharedPreferences("room", 0);
    updates = new Updates(this);
    key = p.getString("current", "");
    seen = Job.rev;
    if (b != null && b.getString("save") != null)
      saving = new File(getFilesDir(), b.getString("save"));
    collapsed = p.getBoolean("remember", true) && p.getBoolean("collapsed", false);
    if (p.getBoolean("clean", true)) cleanCache();
    locked = p.getBoolean("lock", false);
    secure();
    if (locked) getWindow().getDecorView().setVisibility(View.INVISIBLE);
    render();
    if (b == null) {
      if (locked) incoming = getIntent();
      else receive(getIntent());
    }
    handler.post(tick);
  }

  public void onSaveInstanceState(Bundle b) {
    super.onSaveInstanceState(b);
    if (saving != null) b.putString("save", saving.getName());
  }

  protected void onDestroy() {
    updates.cancel();
    handler.removeCallbacksAndMessages(null);
    super.onDestroy();
  }

  protected void onNewIntent(Intent i) {
    super.onNewIntent(i);
    if (locked) {
      incoming = i;
      return;
    }
    if (studio != null && i.getAction() != null && i.getAction().contains("SEND"))
      studio.leave(false);
    receive(i);
  }

  public void onWindowFocusChanged(boolean focused) {
    super.onWindowFocusChanged(focused);
    if (focused && studio != null) studio.immersive();
  }

  public void onConfigurationChanged(android.content.res.Configuration c) {
    super.onConfigurationChanged(c);
    if (studio != null) studio.draw();
    else render();
  }

  Runnable tick =
      new Runnable() {
        public void run() {
          root.setKeepScreenOn(Job.busy && p.getBoolean("awake", false));
          if (locked) {
            handler.postDelayed(this, 350);
            return;
          }
          if (Job.busy) info.setText(Job.status);
          if (!Job.notice.isEmpty()) {
            toast(Job.notice);
            Job.notice = "";
            key = p.getString("current", key);
          }
          if (seen != Job.rev || (!Job.busy && (!Job.error.isEmpty() || !Job.report.isEmpty()))) {
            seen = Job.rev;
            render();
            if (!Job.error.isEmpty()) {
              confirm("Check your files", Job.error, "Close", () -> {});
              Job.error = "";
            }
            if (!Job.report.isEmpty()) {
              confirm("Smart Merge review", Job.report, "Start merge", () -> start("smart"));
              Job.report = "";
            }
          }
          handler.postDelayed(this, 350);
        }
      };

  boolean free() {
    if (Job.busy) {
      toast("Please wait for the current job.");
      return false;
    }
    return true;
  }

  void start(String mode) {
    if (!free()) return;
    if (collecting && !mode.equals("add")) {
      batch();
      return;
    }
    if (key.isEmpty()) {
      create(null);
      return;
    }
    if (!mode.equals("add") && p.getBoolean("notify", true)) notifications();
    Job.busy = true;
    Job.status = "Preparing…";
    startForegroundService(new Intent(this, Job.class).setAction(mode).putExtra("key", key));
  }

  ArrayList<Uri> queue = new ArrayList<>();
  boolean collecting = false;

  void batch() {
    if (!free() || key.isEmpty()) return;
    if (!collecting) {
      collecting = true;
      queue.clear();
      render();
      return;
    }
    Sheet sheet = new Sheet(queue.size() + " shared items");
    sheet.row("Keep collecting", ink, () -> {});
    sheet.row(
        "Discard queue",
        0xffe85d62,
        () -> {
          queue.clear();
          collecting = false;
          render();
        });
    sheet.action(
        "Import into " + name(key),
        () -> {
          collecting = false;
          if (!queue.isEmpty()) {
            Job.imports = new ArrayList<>(queue);
            queue.clear();
            start("add");
          } else render();
        });
    sheet.show();
  }

  void receive(Intent i) {
    if (!Intent.ACTION_SEND.equals(i.getAction())
        && !Intent.ACTION_SEND_MULTIPLE.equals(i.getAction())) return;
    ArrayList<Uri> a = new ArrayList<>();
    try {
      if (Intent.ACTION_SEND.equals(i.getAction()))
        a.add(i.getParcelableExtra(Intent.EXTRA_STREAM));
      else a.addAll(i.getParcelableArrayListExtra(Intent.EXTRA_STREAM));
    } catch (Exception e) {
      a.clear();
    }
    if (a.isEmpty() || a.contains(null)) {
      CharSequence txt = i.getCharSequenceExtra(Intent.EXTRA_TEXT);
      if (txt != null && free() && !collecting) noteShare(txt.toString());
      else toast("Share a file or text.");
      return;
    }
    if (collecting) {
      if (queue.size() + a.size() <= 1000) queue.addAll(a);
      info.setText(queue.size() + " queued   ·   Tap Finish to import");
      return;
    }
    choose(a);
  }

  void select(String id, ArrayList<Uri> a) {
    if (!free() || collecting) return;
    key = id;
    p.edit().putString("current", key).apply();
    render();
    if (a != null) {
      Job.imports = a;
      start("add");
    }
  }

  void pick() {
    if (!free()) return;
    if (key.isEmpty()) {
      create(null);
      return;
    }
    startActivityForResult(
        new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .putExtra(Intent.EXTRA_LOCAL_ONLY, !updates.enabled())
            .setType("*/*")
            .addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            .putExtra(
                Intent.EXTRA_MIME_TYPES,
                kind() == 2
                    ? new String[] {"*/*"}
                    : new String[] {"audio/*", "video/*", "image/*"}),
        1);
  }

  protected void onActivityResult(int code, int result, Intent i) {
    if (result != RESULT_OK || i == null) return;
    if (code == 60 || code == 61) {
      archive(i.getData(), code == 61);
      return;
    }
    if (code == 1) {
      ArrayList<Uri> a = new ArrayList<>();
      ClipData c = i.getClipData();
      if (c != null) for (int n = 0; n < c.getItemCount(); n++) a.add(c.getItemAt(n).getUri());
      else if (i.getData() != null) a.add(i.getData());
      if (free()) {
        Job.imports = a;
        start("add");
      }
    } else if (code == 2 && saving != null) {
      File f = saving;
      saving = null;
      new Thread(
              () -> {
                try (InputStream in = new FileInputStream(f);
                    OutputStream out = getContentResolver().openOutputStream(i.getData())) {
                  byte[] b = new byte[131072];
                  int r;
                  while ((r = in.read(b)) != -1) out.write(b, 0, r);
                  runOnUiThread(() -> toast("Saved"));
                } catch (Exception x) {
                  runOnUiThread(() -> toast("Save failed"));
                }
              })
          .start();
    }
  }

  int mix(int x, int y, float f) {
    return Color.rgb(
        Math.round(Color.red(x) * (1 - f) + Color.red(y) * f),
        Math.round(Color.green(x) * (1 - f) + Color.green(y) * f),
        Math.round(Color.blue(x) * (1 - f) + Color.blue(y) * f));
  }

  Studio studio;
  String[] themes = {
    "Lagoon", "Cobalt", "Orchid", "Ember", "Daybreak", "Porcelain", "Iris", "Rosewater"
  };
  String[] schemes = {
    "091517 102326 1D3437 E8F6F3 A0BEB9 50E1BD 16483E",
    "0B1120 111C30 202E46 EBF3FF A1B4D2 71B4FF 1B3961",
    "191425 251D35 352B49 F7EFFF C1AED7 D6A6FF 51366E",
    "201715 2B201D 412E27 FFF1E8 D3B7AA FFA76D 643723",
    "EAF3EF FAFFFC D9ECE4 132E27 446B60 007B61 C2ECDC",
    "EAF0F7 FFFFFF E0E9F6 172B46 50647B 1B61C6 CFE3FF",
    "F2EFF8 FFFEFF EAE4F4 332442 675674 7845B2 E4D2FA",
    "F9EFEE FFFBFA F3E4E0 402322 77514F A23950 FBCFD4"
  };

  int scheme() {
    return p.getInt(p.getBoolean("global", false) ? "allPalette" : "palette" + key, 0);
  }

  int on() {
    return Color.luminance(accent) > .38 ? 0xff0a1921 : Color.WHITE;
  }

  class Sheet {
    boolean retain;
    Dialog dialog = new Dialog(Main.this);
    LinearLayout body = box(1, bar), wrap = box(1, bar);

    Sheet(String title) {
      dialog.requestWindowFeature(1);
      wrap.setBackground(round(bar, 25));
      wrap.setPadding(d(18), d(14), d(18), d(18));
      LinearLayout h = box(0, 0);
      TextView name = label(title, 21, ink);
      name.setTypeface(Typeface.DEFAULT_BOLD);
      add(h, name, 0, -2, 1);
      add(h, button("×", panel, ink, dialog::dismiss), 40, 40, 0);
      add(wrap, h, -1, 62, 0);
      ScrollView sc = new ScrollView(Main.this);
      sc.addView(body);
      add(wrap, sc, -1, -2, 1);
      dialog.setContentView(wrap);
      dialog.getWindow().setBackgroundDrawable(new ColorDrawable(0));
    }

    void show() {
      dialogs.add(dialog);
      dialog.setOnDismissListener(v -> dialogs.remove(dialog));
      if (p.getBoolean("lock", false)) dialog.getWindow().addFlags(8192);
      dialog.show();
      int w = getResources().getConfiguration().screenWidthDp;
      dialog.getWindow().setLayout(d(Math.min(470, w - 28)), -2);
    }

    void action(String text, Runnable go) {
      TextView b =
          button(
              text,
              accent,
              on(),
              () -> {
                dialog.dismiss();
                go.run();
              });
      add(wrap, b, -1, 48, 0);
    }

    void row(String text, int color, Runnable go) {
      TextView b = label(text, 16, color);
      b.setBackgroundResource(android.R.drawable.list_selector_background);
      b.setOnClickListener(v -> {
        if (!retain) dialog.dismiss();
        go.run();
      });
      add(body, b, -1, 52, 0);
    }
  }

  void selectFrom(String title, String[] labels, java.util.function.IntConsumer fn) {
    Sheet s = new Sheet(title);
    for (int i = 0; i < labels.length; i++) {
      int j = i;
      s.row(labels[i], ink, () -> fn.accept(j));
    }
    s.show();
  }

  void confirm(String title, String text, String action, Runnable go) {
    Sheet s = new Sheet(title);
    TextView t = label(text, 15, sub);
    t.setMaxLines(20);
    t.setPadding(d(10), d(12), d(10), d(20));
    add(s.body, t, -1, -2, 0);
    s.action(action, go);
    s.show();
  }

  void choose(ArrayList<Uri> a) {
    if (!free()) return;
    Sheet s = new Sheet(a == null ? "Library" : "Choose a destination");
    if (a != null)
      add(
          s.body,
          label(a.size() == 1 ? "1 shared file" : a.size() + " shared files", 14, sub),
          -1,
          34,
          0);
    for (int j = 0; j < rooms.length(); j++) {
      String id = rooms.optString(j);
      if (a != null && p.getInt("kind" + id, 0) == 1) continue;
      LinearLayout r = box(0, 0);
      r.setBackground(round(id.equals(key) ? bubble : panel, 16));
      gap(r, 12);
      TextView badge = button(name(id).substring(0, 1).toUpperCase(), bar, accent, () -> {});
      badge.setClickable(false);
      badge.setFocusable(false);
      add(r, badge, 44, 44, 0);
      LinearLayout desc = box(1, 0);
      TextView title = label(name(id), 16, ink);
      title.setSingleLine();
      title.setTypeface(Typeface.DEFAULT_BOLD);
      add(desc, title, -1, -2, 0);
      int count = 0;
      try {
        count = new JSONArray(p.getString(id, "[]")).length();
      } catch (Exception ignored) {
      }
      add(
          desc,
          label(types[p.getInt("kind" + id, 0)] + "   ·   " + count + " messages", 13, sub),
          -1,
          -2,
          0);
      add(r, desc, 0, -2, 1);
      Glyph g = new Glyph(true);
      g.paint.setColor(sub);
      g.setRotation(-90);
      g.setClickable(false);
      g.setFocusable(false);
      add(r, g, 44, 44, 0);
      r.setOnClickListener(v -> {
        s.dialog.dismiss();
        select(id, a);
      });
      add(s.body, r, -1, 74, 0);
      add(s.body, new View(this), 1, 8, 0);
    }
    add(s.body, new View(this), 1, 6, 0);
    s.action("Create new", () -> create(a));
    s.show();
  }

  void create(ArrayList<Uri> a) {
    Sheet s = new Sheet("Add to library");
    mediaChoice(s, "Project", "Arrange and merge photos, audio or videos.", () -> rename("", a, 0));
    if (a == null)
      mediaChoice(s, "Note", "Keep text messages and links together.", () -> rename("", null, 1));
    mediaChoice(s, "Save", "Store messages, links and files of any type.", () -> rename("", a, 2));
    s.show();
  }

  void rename(String target, ArrayList<Uri> a) {
    rename(target, a, p.getInt("kind" + target, 0));
  }

  void rename(String target, ArrayList<Uri> a, int type) {
    String initialText = sharedText;
    sharedText = null;
    if (!free() || collecting) return;
    Sheet s = new Sheet(target.isEmpty() ? "New " + types[type] : "Rename " + types[type]);
    EditText e = new EditText(this);
    e.setTextColor(ink);
    e.setHintTextColor(sub);
    e.setTextSize(17);
    e.setHint(types[type] + " name");
    e.setSingleLine();
    e.setFilters(new android.text.InputFilter[] {new android.text.InputFilter.LengthFilter(55)});
    e.setText(name(target));
    e.selectAll();
    e.setBackground(round(panel, 15));
    e.setPadding(d(16), 0, d(12), 0);
    LinearLayout field = box(0, 0);
    TextView initial = button("+", bubble, accent, () -> e.requestFocus());
    initial.setTextSize(21);
    add(field, initial, 52, 52, 0);
    gap(field, 12);
    add(field, e, 0, 54, 1);
    add(s.body, field, -1, 84, 0);
    add(s.body, new View(this), 1, 12, 0);
    e.addTextChangedListener(
        new android.text.TextWatcher() {
          public void onTextChanged(CharSequence name, int a, int b, int c) {
            String v = name.toString().trim();
            initial.setText(v.isEmpty() ? "+" : v.substring(0, 1).toUpperCase());
          }

          public void afterTextChanged(android.text.Editable e) {}

          public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
        });
    if (!target.isEmpty()) initial.setText(name(target).substring(0, 1).toUpperCase());
    TextView ok =
        button(
            target.isEmpty() ? "Create " + types[type] : "Save name",
            accent,
            on(),
            () -> {
              String title = e.getText().toString().trim();
              if (title.isEmpty()) {
                e.setError("Enter a name");
                return;
              }
              String id = target.isEmpty() ? UUID.randomUUID().toString() : target;
              if (target.isEmpty()) {
                rooms.put(id);
                p.edit().putInt("kind" + id, type).apply();
                Output.copy(p, id);
                p.edit()
                    .putInt("merge" + id, p.getInt("newMerge", 0))
                    .putInt("effect" + id, p.getInt("newEffect", 0))
                    .apply();
              }
              p.edit().putString("name" + id, title).putString("rooms", rooms.toString()).apply();
              s.dialog.dismiss();
              select(id, a);
              if (initialText != null && type > 0) compose(initialText);
            });
    add(s.wrap, ok, -1, 50, 0);
    e.setOnEditorActionListener((v, act, event) -> {
      ok.performClick();
      return true;
    });
    s.dialog.getWindow().setSoftInputMode(5);
    s.show();
    e.requestFocus();
  }

  class MenuIcon extends View {
    final int kind;
    final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG);

    MenuIcon(int k) {
      super(Main.this);
      kind = k;
      brush.setColor(ink);
      brush.setStyle(Paint.Style.STROKE);
      brush.setStrokeWidth(1.7f);
      brush.setStrokeJoin(Paint.Join.ROUND);
      brush.setStrokeCap(Paint.Cap.ROUND);
    }

    protected void onDraw(Canvas c) {
      float z = getResources().getDisplayMetrics().density;
      c.translate(getWidth() / 2f, getHeight() / 2f);
      c.scale(z, z);
      c.translate(-12, -12);
      if (kind == 0) {
        Path line = new Path();
        line.moveTo(12, 4);
        line.lineTo(7, 4);
        line.quadTo(3, 4, 3, 8);
        line.lineTo(3, 17);
        line.quadTo(3, 21, 7, 21);
        line.lineTo(16, 21);
        line.quadTo(20, 21, 20, 17);
        line.lineTo(20, 12);
        c.drawPath(line, brush);
        Path nib = new Path();
        nib.moveTo(9, 15);
        nib.lineTo(10, 11);
        nib.lineTo(18, 3);
        nib.quadTo(19.5f, 1.5f, 21, 3);
        nib.quadTo(22.5f, 4.5f, 21, 6);
        nib.lineTo(13, 14);
        nib.close();
        c.drawPath(nib, brush);
        c.drawLine(17, 4, 20, 7, brush);
      } else if (kind == 1) {
        c.drawLine(3, 6, 21, 6, brush);
        Path bin = new Path();
        bin.moveTo(5, 6);
        bin.lineTo(6, 19);
        bin.quadTo(6, 21, 8, 21);
        bin.lineTo(16, 21);
        bin.quadTo(18, 21, 18, 19);
        bin.lineTo(19, 6);
        bin.moveTo(9, 6);
        bin.lineTo(9, 4);
        bin.quadTo(9, 3, 10, 3);
        bin.lineTo(14, 3);
        bin.quadTo(15, 3, 15, 4);
        bin.lineTo(15, 6);
        c.drawPath(bin, brush);
        c.drawLine(10, 10, 10, 17, brush);
        c.drawLine(14, 10, 14, 17, brush);
      } else {
        brush.setStyle(Paint.Style.FILL);
        for (int j = 6; j <= 18; j += 6) c.drawCircle(12, j, 1.65f, brush);
      }
    }
  }

  void manage(String id, View anchor) {
    if (!free() || collecting) return;
    LinearLayout stack = box(1, 0);
    stack.setPadding(d(6), d(6), d(6), d(6));
    GradientDrawable surface = round(mix(bar, panel, .35f), 18);
    surface.setStroke(1, mix(ink, bar, .81f));
    stack.setBackground(surface);
    PopupWindow popup = new PopupWindow(stack, d(198), d(112), true);
    popup.setElevation(d(14));
    popup.setOutsideTouchable(true);
    popup.setBackgroundDrawable(new ColorDrawable(0));
    popup.setOverlapAnchor(false);
    for (int i = 0; i < 2; i++) {
      int k = i;
      LinearLayout line = box(0, 0);
      add(stack, line, -1, 50, 0);
      gap(line, 3);
      add(line, new MenuIcon(k), 40, 50, 0);
      TextView tx = label(k == 0 ? "Rename" : "Delete", 16, ink);
      tx.setPadding(d(4), 0, 0, 0);
      add(line, tx, 0, -1, 1);
      line.setBackground(
          new RippleDrawable(
              android.content.res.ColorStateList.valueOf(mix(bar, ink, .14f)),
              null,
              round(Color.WHITE, 12)));
      line.setOnHoverListener((v, e) -> {
        line.setBackground(
            e.getAction() == MotionEvent.ACTION_HOVER_EXIT
                ? round(0, 12)
                : round(mix(bar, ink, .11f), 12));
        return false;
      });
      line.setFocusable(true);
      line.setOnClickListener(v -> {
        popup.dismiss();
        if (k == 0) rename(id, null);
        else deleteRoom(id);
      });
    }
    anchor.setBackground(round(panel, 16));
    popup.setOnDismissListener(() -> anchor.setBackground(null));
    place(popup, anchor);
  }

  void deleteRoom(String id) {
    if (id.isEmpty() || !free() || collecting) return;
    confirm(
        "Delete “" + name(id) + "”?",
        "This removes its messages, private media copies and merged replies. Saved exports and"
            + " original files stay on your device.",
        "Delete project",
        () -> {
          if (!free() || collecting) return;
          try {
            JSONArray old = new JSONArray(p.getString(id, "[]"));
            JSONArray rest = new JSONArray();
            for (int j = 0; j < rooms.length(); j++)
              if (!id.equals(rooms.optString(j))) rest.put(rooms.optString(j));
            String next = id.equals(key) ? rest.optString(0, "") : key;
            SharedPreferences.Editor change =
                p.edit().putString("rooms", rest.toString()).putString("current", next);
            for (String prefix :
                new String[] {
                  "",
                  "name",
                  "kind",
                  "quality",
                  "ratio",
                  "duration",
                  "merge",
                  "effect",
                  "color",
                  "theme",
                  "palette",
                  "plume",
                  "paper",
                  "draft",
                  "plan"
                }) change.remove(prefix + id);
            if (!change.commit()) {
              toast("Could not update storage");
              return;
            }
            for (int j = 0; j < old.length(); j++) {
              String file = old.optJSONObject(j).optString("id");
              if (file.matches("[a-f0-9-]{36}[.][a-z0-9]{2,6}"))
                new File(getFilesDir(), file).delete();
            }
            key = next;
            render();
            toast("Deleted from library");
          } catch (Exception e) {
            toast("Unable to delete project");
          }
        });
  }

  static final String[] effects = Effects.names;

  void transitions() {
    returnSettings = false;
    transitions(false);
  }

  void transitions(boolean defaults) {
    if ((!defaults && key.isEmpty()) || !free()) return;
    String pref = defaults ? "newEffect" : "effect" + key;
    int[] m = {p.getInt(pref, 0)};
    Sheet s = new Sheet(defaults ? "New project transition" : "Slide transitions");
    String speed = Output.labels[2][Output.get(p, defaults ? "Default" : key, 2)];
    Demo demo = new Demo(this, m[0]);
    demo.ms = Output.ms(p, defaults ? "Default" : key);
    s.wrap.addView(demo, 1, new LinearLayout.LayoutParams(-1, d(88)));
    TextView cap = label(m[0] == 0 ? "Instant cut" : effects[m[0]] + "   ·   " + speed, 14, sub);
    s.wrap.addView(cap, 2, new LinearLayout.LayoutParams(-1, d(38)));
    ArrayList<TextView> opts = new ArrayList<>();
    for (int i = 0; i < effects.length; i += 2) {
      LinearLayout r = box(0, 0);
      add(s.body, r, -1, 47, 0);
      for (int j = i; j < i + 2; j++) {
        int k = j;
        TextView b =
            button(
                effects[j],
                k == m[0] ? bubble : 0,
                k == m[0] ? accent : ink,
                () -> {
                  m[0] = k;
                  demo.set(k);
                  cap.setText(effects[k] + (k == 0 ? "" : "   ·   " + speed));
                  for (int a = 0; a < opts.size(); a++) {
                    opts.get(a).setBackground(round(k == a ? bubble : 0, 20));
                    opts.get(a).setTextColor(k == a ? accent : ink);
                  }
                });
        opts.add(b);
        add(r, b, 0, 44, 1);
      }
    }
    s.action(
        defaults ? "Save for new projects" : "Apply to this project",
        () -> {
          p.edit().putInt(pref, m[0]).apply();
          render();
          if (returnSettings && settingsPanel != null && settingsPanel.sheet.dialog.isShowing())
            settingsPanel.open(tab);
        });
    s.show();
  }

  int paper() {
    return p.getInt("paper" + key, p.getBoolean("plume" + key, true) ? 0 : 7);
  }

  Drawable paperArt(int n, boolean sample) {
    float u = getResources().getDisplayMetrics().density * (sample ? .52f : 1);
    int color = scheme() >= 4 ? Color.BLACK : Color.LTGRAY;
    Drawable art = n == 0 ? new Plumes(u, color) : new Paper(n, u, color, sample);
    if (sample) art.setAlpha(115);
    return art;
  }

  void wallpapers(Sheet s) {
    for (int j = 0; j < 8; j += 2) {
      LinearLayout row = box(0, bar);
      add(s.body, row, -1, 108, 0);
      for (int i = j; i < j + 2; i++) {
        int n = i;
        LinearLayout cell = box(1, 0);
        GradientDrawable frame = round(bg, 16);
        frame.setStroke(n == paper() ? d(2) : 1, n == paper() ? accent : panel);
        cell.setBackground(frame);
        cell.setPadding(d(4), d(4), d(4), d(2));
        View tile = new View(this);
        tile.setBackground(paperArt(n, true));
        add(cell, tile, -1, 56, 0);
        TextView tag = label(Paper.titles[n], 14, n == paper() ? accent : ink);
        tag.setGravity(17);
        add(cell, tag, -1, 34, 0);
        cell.setOnClickListener(v -> {
          p.edit().putInt("paper" + key, n).apply();
          settingsPanel.repaint();
        });
        gap(row, 4);
        add(row, cell, 0, 98, 1);
        gap(row, 4);
      }
    }
  }

  void mediaChoice(Sheet s, String title, String hint, Runnable go) {
    LinearLayout row = box(1, 0);
    row.setPadding(d(8), d(13), d(8), d(13));
    row.setBackgroundResource(android.R.drawable.list_selector_background);
    TextView t = label(title, 17, ink);
    t.setTypeface(Typeface.DEFAULT_BOLD);
    add(row, t, -1, -2, 0);
    TextView desc = label(hint, 14, sub);
    desc.setMaxLines(4);
    desc.setPadding(0, d(4), 0, 0);
    add(row, desc, -1, -2, 0);
    row.setOnClickListener(v -> {
      if (!s.retain) s.dialog.dismiss();
      go.run();
    });
    add(s.body, row, -1, -2, 0);
  }

  void addMenu() {
    if (collecting) {
      batch();
      return;
    }
    if (key.isEmpty()) {
      create(null);
      return;
    }
    Sheet s = new Sheet("Add media");
    mediaChoice(
        s,
        "Choose files",
        "Select one or more photos, audio files or videos from this device.",
        this::pick);
    mediaChoice(
        s,
        "Collect multiple shares",
        "Group several shares from WhatsApp or Telegram into one import. Tap to see how.",
        () ->
            confirm(
                "Collect multiple shares",
                "1   Tap Start collecting and leave Keeproom running in the background.\n\n"
                    + "2   In WhatsApp or Telegram, select files and share them to Keeproom. Repeat"
                    + " for each batch.\n\n"
                    + "3   Check the queued count, tap Finish, then confirm Import. Files are added"
                    + " in the order received.",
                "Start collecting",
                this::batch));
    s.show();
  }

  static final String[] modes = {"Quick Merge", "Smart Merge", "Manual Merge"};

  void runMode(int j) {
    if (key.isEmpty()) {
      create(null);
      return;
    }
    if (j == 2) manual();
    else start(j == 0 ? "quick" : "check");
  }

  SettingsPanel settingsPanel;
  int tab = 0;

  class SettingsPanel {
    final Sheet sheet = new Sheet("Settings");
    final String[] categories = {
      "New project defaults",
      "Current project",
      "Appearance",
      "Export",
      "Privacy & network",
      "Storage",
      "Backup & restore",
      "Updates"
    };
    final TextView[] nav = new TextView[categories.length];
    final LinearLayout shell = box(0, bar),
        left = box(1, 0),
        rail = box(1, 0),
        right = box(1, 0),
        content = box(1, 0);
    final ScrollView bodyScroll = new ScrollView(Main.this);
    final int w = getResources().getConfiguration().screenWidthDp,
        h = getResources().getConfiguration().screenHeightDp;
    final boolean roomy = w >= 690;
    String expanded = "";
    final TextView heading = label("", 22, ink);

    class Icon extends View {
      int k;
      Paint a = new Paint(1);

      Icon(int n) {
        super(Main.this);
        k = n;
        a.setStyle(Paint.Style.STROKE);
        a.setStrokeCap(Paint.Cap.ROUND);
        a.setStrokeJoin(Paint.Join.ROUND);
        a.setStrokeWidth(1.8f);
      }

      protected void onDraw(Canvas c) {
        float unit = getWidth() / 28f;
        c.translate(2 * unit, (getHeight() - unit * 24) / 2);
        c.scale(unit, unit);
        a.setColor(k == tab ? accent : sub);
        switch (k) {
          case 0:
            for (int j = 0; j < 3; j++) {
              float y = 5 + j * 7, x = j == 1 ? 15 : 8;
              c.drawLine(3, y, x - 2, y, a);
              c.drawLine(x + 2, y, 21, y, a);
              c.drawCircle(x, y, 2, a);
            }
            break;
          case 1:
            c.drawRoundRect(2, 4, 22, 20, 3, 3, a);
            Path play = new Path();
            play.moveTo(10, 8);
            play.lineTo(16, 12);
            play.lineTo(10, 16);
            play.close();
            c.drawPath(play, a);
            break;
          case 2:
            c.drawCircle(12, 12, 9, a);
            c.drawArc(6, 3, 18, 21, 90, 180, false, a);
            c.drawLine(12, 3, 12, 21, a);
            break;
          case 3:
            c.drawLine(12, 3, 12, 15, a);
            c.drawLine(7, 10, 12, 15, a);
            c.drawLine(17, 10, 12, 15, a);
            c.drawLine(3, 15, 3, 20, a);
            c.drawLine(3, 20, 21, 20, a);
            c.drawLine(21, 20, 21, 15, a);
            break;
          case 4:
            c.drawRoundRect(4, 10, 20, 21, 3, 3, a);
            c.drawArc(7, 2, 17, 17, 180, 180, false, a);
            c.drawLine(12, 14, 12, 17, a);
            break;
          case 5:
            c.drawOval(4, 3, 20, 9, a);
            for (int y : new int[] {9, 15}) c.drawArc(4, y, 20, y + 6, 0, 180, false, a);
            c.drawLine(4, 6, 4, 18, a);
            c.drawLine(20, 6, 20, 18, a);
            break;
          case 7:
            c.drawCircle(12, 12, 9, a);
            c.drawLine(12, 17, 12, 7, a);
            c.drawLine(8, 11, 12, 7, a);
            c.drawLine(16, 11, 12, 7, a);
            break;
          default:
            c.drawArc(3, 3, 21, 21, 190, 306, false, a);
            c.drawLine(3, 4, 3, 11, a);
            c.drawLine(3, 11, 9, 11, a);
            c.drawLine(12, 7, 12, 12, a);
            c.drawLine(12, 12, 15, 14, a);
        }
      }
    }

    void show() {
      settingsPanel = this;
      sheet.retain = true;
      sheet.dialog.setContentView(shell);
      shell.setBackground(round(bar, 26));
      shell.setClipToOutline(true);
      left.setBackgroundColor(mix(panel, bar, .42f));
      left.setPadding(d(12), d(10), d(12), d(10));
      add(shell, left, roomy ? Math.min(315, w / 3 + 14) : -1, -1, 0);
      LinearLayout lh = box(0, 0);
      add(left, lh, -1, 66, 0);
      TextView title = label("Settings", 25, ink);
      title.setTypeface(Typeface.DEFAULT_BOLD);
      add(lh, title, 0, -1, 1);
      if (!roomy) add(lh, button("×", panel, ink, sheet.dialog::dismiss), 42, 42, 0);
      ScrollView sc = new ScrollView(Main.this);
      sc.addView(rail);
      add(left, sc, -1, 0, 1);
      for (int i = 0; i < categories.length; i++) {
        int k = i;
        LinearLayout row = box(0, 0);
        gap(row, 10);
        add(row, new Icon(k), 28, 42, 0);
        nav[i] = label(categories[i], 16, ink);
        add(row, nav[i], 0, -1, 1);
        row.setOnClickListener(v -> open(k));
        add(rail, row, -1, 58, 0);
        add(rail, new View(Main.this), -1, 4, 0);
      }
      right.setPadding(d(roomy ? 20 : 8), d(10), d(roomy ? 20 : 8), d(16));
      if (!roomy) heading.setTextSize(16);
      add(shell, right, 0, -1, 1);
      LinearLayout top = box(0, 0);
      add(right, top, -1, 66, 0);
      if (!roomy) add(top, button("Back", panel, ink, this::back), 62, 42, 0);
      heading.setTypeface(Typeface.DEFAULT_BOLD);
      add(top, heading, 0, -1, 1);
      add(top, button("×", panel, ink, sheet.dialog::dismiss), 42, 42, 0);
      bodyScroll.addView(content);
      add(right, bodyScroll, -1, 0, 1);
      sheet.body = content;
      open(tab);
      if (!roomy && tab == 0) back();
      sheet.dialog.setOnKeyListener((v, keyCode, event) -> {
        if (keyCode == 4 && !roomy && right.getVisibility() == 0) {
          if (event.getAction() == 1) back();
          return true;
        }
        return false;
      });
      sheet.show();
      sheet.dialog.getWindow().setLayout(d(Math.min(1050, w - 32)), d(Math.min(740, h - 42)));
    }

    void back() {
      left.setVisibility(0);
      right.setVisibility(8);
    }

    void hint(String text) {
      TextView t = label(text, 14, sub);
      t.setMaxLines(6);
      t.setPadding(d(10), d(6), d(10), d(16));
      add(content, t, -1, -2, 0);
    }

    void entry(String title, String value, Runnable go) {
      LinearLayout row = box(0, 0);
      row.setBackground(
          new RippleDrawable(
              android.content.res.ColorStateList.valueOf(panel), null, round(Color.WHITE, 10)));
      row.setOnClickListener(v -> go.run());
      add(content, row, -1, 62, 0);
      add(row, label(title, roomy ? 16 : 14, ink), 0, -1, 1);
      TextView val = label(value, roomy ? 15 : 13, accent);
      val.setGravity(21);
      val.setMaxWidth(d(roomy ? 220 : 135));
      add(row, val, -2, -1, 0);
      Glyph arrow = new Glyph(true);
      arrow.paint.setColor(sub);
      arrow.setRotation(value.equals("") ? 0 : -90);
      arrow.setClickable(false);
      arrow.setFocusable(false);
      add(row, arrow, 22, 30, 0);
      add(
          content,
          new View(Main.this) {
            {
              setBackgroundColor(panel);
            }
          },
          -1,
          1,
          0);
    }

    void expand(String which) {
      int prev = bodyScroll.getScrollY();
      expanded = expanded.equals(which) ? "" : which;
      open(tab);
      bodyScroll.post(() -> bodyScroll.scrollTo(0, prev));
    }

    void repaint() {
      int prev = bodyScroll.getScrollY();
      render();
      shell.setBackground(round(bar, 26));
      left.setBackgroundColor(mix(panel, bar, .42f));
      heading.setTextColor(ink);
      LinearLayout header = (LinearLayout) left.getChildAt(0);
      ((TextView) header.getChildAt(0)).setTextColor(ink);
      LinearLayout top = (LinearLayout) right.getChildAt(0);
      for (LinearLayout container : new LinearLayout[] {top, header})
        for (int i = 0; i < container.getChildCount(); i++) {
          TextView t = (TextView) container.getChildAt(i);
          if (t != heading && !t.getText().equals("Settings")) {
            t.setBackground(round(panel, 26));
            t.setTextColor(ink);
          }
        }
      open(tab);
      bodyScroll.post(() -> bodyScroll.scrollTo(0, prev));
    }

    void option(String title, String pref, String[] labels, int fallback) {
      int cur = p.getInt(pref, fallback);
      entry(title, labels[cur], () -> expand(pref));
      if (!expanded.equals(pref)) return;
      for (int i = 0; i < labels.length; i += 2) {
        LinearLayout row = box(0, 0);
        add(content, row, -1, 50, 0);
        for (int j = i; j < i + 2; j++) {
          int k = j;
          if (j == labels.length) {
            add(row, new View(Main.this), 0, 1, 1);
            continue;
          }
          boolean allowed =
              !title.equals("Export quality")
                  || j != 2
                  || Output.capable(3840, 2160)
                  || Output.capable(2160, 3840);
          add(
              row,
              button(
                  labels[j] + (allowed ? "" : " (unavailable)"),
                  j == cur ? bubble : 0,
                  !allowed ? sub : j == cur ? accent : ink,
                  () -> {
                    if (allowed && free()) {
                      p.edit().putInt(pref, k).apply();
                      repaint();
                    }
                  }),
              0,
              46,
              1);
        }
      }
    }

    void open(int n) {
      if (n != tab) expanded = "";
      tab = n;
      if (!roomy) left.setVisibility(8);
      right.setVisibility(0);
      for (int j = 0; j < nav.length; j++) {
        LinearLayout row = (LinearLayout) nav[j].getParent();
        row.setBackground(round(j == n ? bubble : 0, 15));
        row.getChildAt(1).invalidate();
        nav[j].setTextColor(j == n ? accent : ink);
        nav[j].setTypeface(j == n ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
      }
      heading.setText(categories[n]);
      content.removeAllViews();
      bodyScroll.scrollTo(0, 0);
      Sheet s = sheet;
      if (n <= 1) {
        boolean defaults = n == 0;
        String id = defaults ? "Default" : key;
        if (!defaults && (key.isEmpty() || kind() != 0)) {
          hint("Open a project in the Library to change its merge settings.");
          return;
        }
        hint(
            defaults
                ? "Changes here apply only to projects you create from now on."
                : name(key) + "   ·   These choices apply only to this project.");
        option("Merge mode", defaults ? "newMerge" : "merge" + key, modes, 0);
        entry(
            "Slide transition",
            effects[p.getInt(defaults ? "newEffect" : "effect" + key, 0)],
            () -> {
              returnSettings = true;
              transitions(defaults);
            });
        for (int j = 0; j < 3; j++)
          option(Output.titles[j], Output.keys[j] + id, Output.labels[j], j == 2 ? 1 : 0);
        hint(
            "Original uses the first photo’s proportions. Video-only joins keep the source"
                + " format.");
      }
      if (n == 2) {
        entry("Color theme", themes[scheme()], () -> expand("theme"));
        if (expanded.equals("theme")) theme(s);
        if (!key.isEmpty()) entry("Wallpaper", Paper.titles[paper()], () -> expand("paper"));
        if (expanded.equals("paper")) wallpapers(s);
        Switch sw = new Switch(Main.this);
        tint(sw);
        sw.setText("One theme for all projects");
        sw.setTextSize(16);
        sw.setTextColor(ink);
        sw.setPadding(d(10), 0, d(10), 0);
        sw.setChecked(p.getBoolean("global", false));
        sw.setOnCheckedChangeListener((v, b) -> {
          int prev = scheme();
          p.edit().putBoolean("global", b).putInt("allPalette", prev).apply();
          repaint();
        });
        add(content, sw, -1, 54, 0);
        switchRow(s, "Editing icons instead of labels", "editorIcons", false);
        switchRow(s, "Show filenames in Manual Merge", "editorNames", false);
        switchRow(s, "Collapsible sidebar", "collapse", true);
        switchRow(s, "Swipe to open and close", "swipe", true);
        switchRow(s, "Remember sidebar position", "remember", true);
      }
      if (n == 3) {
        switchRow(s, "Normalize audio levels", "normalize", false);
        hint(
            "Balances recordings in audio merges and slideshows. Converts audio to mono AAC and"
                + " takes extra time.");
        switchRow(s, "Save a copy in Downloads", "autosave", false);
        switchRow(s, "Completion notifications", "notify", true);
        switchRow(s, "Keep screen awake during export", "awake", false);
      }
      if (n == 4) {
        switchRow(s, "App lock", "lock", false);
        hint("Require biometrics or the device lock when returning to Keeproom.");
        switchRow(s, "Network access", "network", false);
        hint(
            "Off by default. Turning this on allows HTTPS link previews, GitHub update checks and"
                + " cloud destinations. Editing and local storage work offline.");
        switchRow(s, "Confirm before removing items", "confirm", true);
      }
      if (n == 5) {
        switchRow(s, "Clear temporary files on launch", "clean", true);
        storage(s);
      }
      if (n == 6) backup(s);
      if (n == 7) {
        hint(
            "Keeproom "
                + updates.installed
                + "   ·   "
                + (updates.enabled() ? "Network access enabled" : "Offline"));
        s.row("Check for updates", accent, () -> updates.check(true));
        long last = p.getLong("lastCheck", 0);
        if (last > 0)
          hint(
              "Last checked "
                  + java.text.DateFormat.getDateTimeInstance(2, 3).format(new Date(last)));
        switchRow(s, "Check automatically when online", "updateChecks", true);
        hint(
            "Checks GitHub once a day while Keeproom is open and Network access is on. You choose"
                + " whether to open a release.");
        switchRow(s, "Remind me after 90 days offline", "offlineReminder", true);
        hint("A reminder stays on this device. It never turns on Network access.");
        s.row("Privacy & network", ink, () -> open(4));
      }
    }
  }

  boolean returnSettings;

  void settings() {
    if (free()) new SettingsPanel().show();
  }

  void removeReplies() {
    if (!free()) return;
    ArrayList<File> remove = new ArrayList<>();
    JSONArray kept = new JSONArray();
    for (int i = 0; i < list.length(); i++) {
      JSONObject x = list.optJSONObject(i);
      if (x.has("out")) remove.add(new File(getFilesDir(), x.optString("id")));
      else kept.put(x);
    }
    if (remove.isEmpty()) {
      toast("No merged replies");
      return;
    }
    confirm(
        "Remove " + remove.size() + " replies?",
        "Original inputs and saved exports will stay on your device.",
        "Remove replies",
        () -> {
          if (free() && p.edit().putString(key, kept.toString()).commit()) {
            for (File f : remove) f.delete();
            render();
          }
        });
  }

  void theme(Sheet s) {
    for (int i = 0; i < 8; i += 2) {
      LinearLayout r = box(0, 0);
      add(s.body, r, -1, 78, 0);
      for (int j = i; j < i + 2; j++) {
        int k = j;
        String[] colors = schemes[j].split(" ");
        int b = Color.parseColor("#" + colors[0]), a = Color.parseColor("#" + colors[5]);
        TextView t =
            button(
                (k == scheme() ? "✓  " : "") + themes[k],
                b,
                a,
                () -> {
                  p.edit()
                      .putInt(p.getBoolean("global", false) ? "allPalette" : "palette" + key, k)
                      .apply();
                  settingsPanel.repaint();
                });
        GradientDrawable g = round(b, 17);
        g.setStroke(d(k == scheme() ? 3 : 1), k == scheme() ? accent : panel);
        t.setBackground(g);
        gap(r, 4);
        add(r, t, 0, 66, 1);
        gap(r, 4);
      }
    }
  }

  class Glyph extends View {
    Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    boolean caret;

    Glyph(boolean arrow) {
      super(Main.this);
      caret = arrow;
      paint.setColor(arrow ? on() : ink);
      setClickable(true);
      setFocusable(true);
      if (!arrow) setBackground(round(panel, 26));
    }

    protected void onDraw(Canvas c) {
      float x = getWidth() / 2f, y = getHeight() / 2f;
      if (caret) {
        Path p = new Path();
        p.moveTo(x - d(6), y - d(3));
        p.lineTo(x + d(6), y - d(3));
        p.lineTo(x, y + d(3));
        p.close();
        c.drawPath(p, paint);
      } else {
        paint.setStrokeWidth(d(2));
        paint.setStrokeCap(Paint.Cap.ROUND);
        c.drawLine(x - d(8), y, x + d(8), y, paint);
        c.drawLine(x, y - d(8), x, y + d(8), paint);
      }
    }
  }

  void menuMerge(View anchor) {
    if (!free()) return;
    LinearLayout options = box(1, bar);
    options.setPadding(d(10), d(10), d(10), d(10));
    options.setBackground(round(bar, 20));
    PopupWindow pop = new PopupWindow(options, d(212), d(176), true);
    pop.setElevation(d(12));
    pop.setOutsideTouchable(true);
    pop.setBackgroundDrawable(new ColorDrawable(0));
    anchor.animate().rotation(180).setDuration(150).start();
    pop.setOnDismissListener(() -> anchor.animate().rotation(0).setDuration(150).start());
    int primary = p.getInt("merge" + key, 0);
    String[] names = modes;
    for (int i = 0; i < 3; i++) {
      int j = i;
      TextView t =
          button(
              names[i],
              i == primary ? bubble : 0,
              i == primary ? accent : ink,
              () -> {
                pop.dismiss();
                runMode(j);
              });
      t.setGravity(19);
      add(options, t, -1, 52, 0);
    }
    place(pop, anchor);
  }

  void manual() {
    if (!free() || collecting) return;
    try {
      studio = new Studio(this);
      studio.enter();
    } catch (Exception e) {
      studio = null;
      toast("Add playable media to the project first");
    }
  }

  public void onBackPressed() {
    if (!selected.isEmpty()) {
      selected.clear();
      highlight();
    } else if (studio != null) studio.leave(false);
    else super.onBackPressed();
  }

  public void onPause() {
    resumed = false;
    if (studio != null) studio.pause();
    super.onPause();
  }

  void render() {
    try {
      if (openPopup != null) openPopup.dismiss();
      selected.clear();
      cards.clear();
      indices.clear();
      orderBar = null;
      writer = null;
      list = new JSONArray(p.getString(key, "[]"));
      rooms = new JSONArray(p.getString("rooms", "[]"));
      int theme = scheme();
      String[] values = schemes[theme].split(" ");
      for (int i = 0; i < 7; i++) colors[i] = Color.parseColor("#" + values[i]);
      bg = colors[0];
      bar = colors[1];
      panel = colors[2];
      ink = colors[3];
      sub = colors[4];
      accent = colors[5];
      bubble = colors[6];
      int on = Color.luminance(accent) > .38 ? 0xff101820 : 0xffffffff;
      root = box(0, bg);
      root.setOnApplyWindowInsetsListener((v, i) -> {
        v.setPadding(
            i.getSystemWindowInsetLeft(),
            i.getSystemWindowInsetTop(),
            i.getSystemWindowInsetRight(),
            i.getSystemWindowInsetBottom());
        return i;
      });
      boolean wide = getResources().getConfiguration().screenWidthDp >= 720;
      LinearLayout side = box(1, bar);
      boolean compact = wide && collapsed && p.getBoolean("collapse", true);
      if (slideAnim != null) slideAnim.cancel();
      tracking = dragging = false;
      projectOptions = null;
      sideClip = null;
      if (wide) {
        int full =
            Math.max(
                274,
                Math.min(410, Math.round(getResources().getConfiguration().screenWidthDp * .30f)));
        wideWidth = d(full);
        sideClip = new FrameLayout(this);
        sideClip.setBackgroundColor(bar);
        sideClip.addView(side, new FrameLayout.LayoutParams(wideWidth, -1));
        add(root, sideClip, compact ? 76 : full, -1, 0);
      }
      LinearLayout sh = box(0, bar);
      add(side, sh, -1, 70, 0);
      gap(sh, 16);
      TextView title = label("Library", 24, ink);
      title.setTypeface(Typeface.DEFAULT_BOLD);
      Glyph plus = new Glyph(false);
      plus.setBackground(round(accent, 24));
      plus.paint.setColor(on);
      plus.setContentDescription("Add to library");
      plus.setOnClickListener(v -> create(null));
      add(sh, plus, 44, 44, 0);
      gap(sh, 10);
      add(sh, title, 0, -1, 1);
      ScrollView sv = new ScrollView(this);
      LinearLayout rows = box(1, bar);
      rows.setPadding(d(8), d(6), d(8), 0);
      sv.addView(rows);
      add(side, sv, -1, 0, 1);
      for (int k = 0; k < rooms.length(); k++) {
        String id = rooms.optString(k);
        LinearLayout row = box(0, 0);
        row.setBackground(round(id.equals(key) ? bubble : bar, 19));
        row.setOnClickListener(v -> select(id, null));
        gap(row, 7);
        add(
            row,
            button(
                name(id).substring(0, 1).toUpperCase(),
                id.equals(key) ? accent : panel,
                id.equals(key) ? on : ink,
                () -> select(id, null)),
            46,
            46,
            0);
        row.setContentDescription(name(id));
        row.setTooltipText(name(id));
        gap(row, 8);
        LinearLayout txt = box(1, 0);
        add(txt, label(name(id), 17, ink), -1, -2, 0);
        JSONArray data = new JSONArray(p.getString(id, "[]"));
        add(
            txt,
            label(types[p.getInt("kind" + id, 0)] + "   ·   " + data.length(), 13, sub),
            -1,
            -2,
            0);
        add(row, txt, 0, -2, 1);
        MenuIcon more = new MenuIcon(2);
        more.setContentDescription("Options for " + name(id));
        more.setFocusable(true);
        more.setOnClickListener(v -> manage(id, v));
        add(row, more, 42, 46, 0);
        row.setOnLongClickListener(v -> {
          manage(id, more);
          return true;
        });
        add(rows, row, -1, 76, 0);
        add(rows, new View(this), 1, 4, 0);
      }

      LinearLayout right = box(1, bg);
      add(root, right, 0, -1, .70f);
      LinearLayout head = box(0, bar);
      add(right, head, -1, 70, 0);
      gap(head, 8);
      if (!wide) add(head, button("☰", panel, ink, () -> choose(null)), 44, 44, 0);
      else if (p.getBoolean("collapse", true)) {
        TextView toggle =
            button(
                "",
                panel,
                ink,
                () -> {
                  slide(!collapsed);
                });
        toggle.setContentDescription("Toggle library");
        toggle.setBackground(
            new android.graphics.drawable.Drawable() {
              public int getOpacity() {
                return -3;
              }

              public void setAlpha(int a) {}

              public void setColorFilter(ColorFilter f) {}

              public void draw(Canvas c) {
                Paint a = new Paint(1);
                a.setColor(ink);
                a.setStrokeWidth(d(2));
                a.setStyle(Paint.Style.STROKE);
                c.drawRoundRect(d(10), d(12), d(34), d(32), d(4), d(4), a);
                c.drawLine(d(18), d(13), d(18), d(31), a);
              }
            });
        add(head, toggle, 44, 44, 0);
      }
      LinearLayout htxt = box(1, 0);
      add(head, htxt, 0, -2, 1);
      add(htxt, label(key.isEmpty() ? "Keeproom" : name(key), wide ? 19 : 16, ink), -1, -2, 0);
      int count = 0;
      for (int j = 0; j < list.length(); j++) if (!list.getJSONObject(j).has("out")) count++;
      info =
          label(
              kind() > 0
                  ? types[kind()] + "   ·   " + count + " messages"
                  : count
                      + " inputs   ·   "
                      + (list.length() - count)
                      + (list.length() - count == 1 ? " reply" : " replies"),
              13,
              sub);
      if (!wide) info.setTextSize(12);
      info.setPadding(d(10), 0, 0, 0);
      info.setSingleLine();
      ((TextView) htxt.getChildAt(0)).setSingleLine();
      htxt.getChildAt(0).setPadding(d(10), 0, 0, 0);
      add(htxt, info, -1, -2, 0);
      if (!key.isEmpty()) {
        MenuIcon edit = new MenuIcon(2);
        edit.setContentDescription("Project options");
        edit.setOnClickListener(v -> manage(key, v));
        add(head, edit, 42, 44, 0);
        projectOptions = edit;
        edit.setVisibility(!wide || compact ? 0 : 8);
      }
      if (wide) add(head, button("⚙   Settings", 0, accent, this::settings), -2, 42, 0);
      else {
        ImageButton settingsIcon = new ImageButton(this);
        settingsIcon.setImageResource(android.R.drawable.ic_menu_manage);
        settingsIcon.setColorFilter(accent);
        settingsIcon.setBackground(round(panel, 24));
        settingsIcon.setContentDescription("Settings");
        settingsIcon.setTooltipText("Settings");
        settingsIcon.setOnClickListener(v -> settings());
        add(head, settingsIcon, 42, 42, 0);
      }
      gap(head, 10);
      scroll = new ScrollView(this);
      scroll.setBackground(paperArt(paper(), false));
      chat = box(1, 0);
      chat.setPadding(d(14), d(12), d(14), d(12));
      scroll.addView(chat);
      add(right, scroll, -1, 0, 1);
      if (list.length() == 0) {
        TextView tip =
            label(
                kind() > 0
                    ? kind() == 1
                        ? "Type a message or paste a link below."
                        : "Save a message or attach any file."
                    : key.isEmpty()
                        ? "Create your first library item"
                        : "Share from WhatsApp or tap + to add files.\n"
                            + "For slideshows, alternate each photo with its audio.",
                16,
                ink);
        tip.setGravity(17);
        add(chat, tip, -1, 130, 0);
        if (key.isEmpty())
          add(chat, button("Create new", accent, on, () -> create(null)), -2, 48, 0);
      }
      int idx = 0;
      for (int j = 0; j < list.length(); j++) {
        JSONObject x = list.getJSONObject(j);
        message(j, x, x.has("out") ? 0 : ++idx);
      }
      if (kind() > 0) {
        composer(right);
        setContentView(root);
        scroll.post(() -> scroll.fullScroll(130));
        return;
      }
      LinearLayout foot = box(0, bar);
      add(right, foot, -1, 64, 0);
      gap(foot, wide ? 14 : 7);
      Glyph attach = new Glyph(false);
      attach.setContentDescription("Add media");
      attach.setTooltipText("Add media");
      attach.setOnClickListener(v -> addMenu());
      attach.setOnLongClickListener(v -> {
        if (!collecting) pick();
        return true;
      });
      add(foot, attach, 44, 44, 0);
      gap(foot, wide ? 12 : 6);
      if (collecting) {
        info.setText(queue.size() + " queued   ·   Tap Finish to import");
        add(foot, button("Finish", accent, on, this::batch), 102, 46, 0);
      }
      if (wide) add(foot, new View(this), 0, 1, 1);
      LinearLayout split = box(0, 0);
      split.setBackground(round(accent, 26));
      add(foot, split, wide ? 212 : 0, 46, wide ? 0 : 1);
      add(
          split,
          button(
              modes[p.getInt("merge" + key, 0)], 0, on, () -> runMode(p.getInt("merge" + key, 0))),
          0,
          46,
          1);
      if (!wide) {
        TextView mainAction = (TextView) split.getChildAt(0);
        mainAction.setSingleLine();
        mainAction.setAutoSizeTextTypeUniformWithConfiguration(
            11, 15, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
      }
      View rule = new View(this);
      rule.setBackgroundColor(mix(accent, on, .3f));
      add(split, rule, 1, 46, 0);
      Glyph arrow = new Glyph(true);
      arrow.setContentDescription("Merge options");
      arrow.setOnClickListener(v -> menuMerge(arrow));
      add(split, arrow, 46, 46, 0);
      gap(foot, wide ? 10 : 6);
      int fx = p.getInt("effect" + key, 0);
      TextView trans =
          button(
              fx == 0 ? "D" : wide ? effects[fx] : "◐",
              fx == 0 ? panel : bubble,
              fx == 0 ? ink : accent,
              this::transitions);
      trans.setContentDescription("Slideshow transition: " + effects[fx]);
      trans.setTooltipText(effects[fx]);
      add(foot, trans, fx == 0 || !wide ? 46 : -2, 46, 0);
      gap(foot, wide ? 14 : 6);
      if (collecting) {
        split.setVisibility(View.GONE);
        trans.setVisibility(View.GONE);
      }
      orderBar(right, foot);
      setContentView(root);
      scroll.post(() -> scroll.scrollTo(0, chat.getHeight()));
    } catch (Exception e) {
      throw new RuntimeException(e);
    }
  }

  void message(int i, JSONObject x, int n) {
    boolean out = n == 0;
    String type = x.optString("type");
    File f = new File(getFilesDir(), x.optString("id"));
    LinearLayout row = box(0, 0);
    row.setGravity(out ? 3 : 5);
    LinearLayout card = box(1, 0);
    card.setBackground(round(out ? panel : bubble, 16));
    card.setPadding(d(6), d(5), d(6), d(5));
    int width = Math.min(384, getResources().getConfiguration().screenWidthDp - 54);
    add(row, card, width, -2, 0);
    add(chat, row, -1, -2, 0);
    add(chat, new View(this), 1, 8, 0);
    if (type.equals("text")) {
      textCard(i, x, card);
      return;
    }
    if (type.equals("image")) {
      ImageView im = new ImageView(this);
      try {
        im.setImageBitmap(Engine.bitmap(f, 440));
      } catch (Exception ignored) {
      }
      im.setAdjustViewBounds(true);
      im.setMaxHeight(d(200));
      add(card, im, -1, -2, 0);
    }
    LinearLayout line = box(0, 0);
    add(card, line, -1, -2, 0);
    String text =
        out
            ? x.optString("out") + "   ·   " + Engine.time(x.optLong("us"))
            : type.equals("file")
                ? "File"
                : n
                    + "    "
                    + (type.equals("image") ? "Photo" : type.equals("audio") ? "Audio" : "Video")
                    + (type.equals("image") ? "" : "   ·   " + Engine.time(x.optLong("us")));
    TextView play = null;
    if (!type.equals("image") && !type.equals("file")) {
      play =
          button(
              "▶",
              accent,
              on(),
              () -> {
                if (!selected.isEmpty() && !out) selectCard(i);
                else open(f, false);
              });
      add(line, play, 42, 42, 0);
    }
    LinearLayout details = box(1, 0);
    add(line, details, 0, -2, 1);
    add(details, label(text, 15, ink), -1, -2, 0);
    if (!out) {
      TextView fileName = label(x.optString("name"), 12, sub);
      fileName.setSingleLine();
      fileName.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
      add(details, fileName, -1, -2, 0);
    }
    MenuIcon more = new MenuIcon(2);
    more.setContentDescription("Item options");
    add(line, more, 42, 44, 0);
    more.setOnClickListener(v -> menu(v, i, x, f));
    card.setOnClickListener(v -> {
      if (!selected.isEmpty() && !out) selectCard(i);
      else open(f, false);
    });
    if (!out && kind() == 0) bind(i, card, play, more);
    if (out || kind() == 2) {
      LinearLayout actions = box(0, 0);
      add(card, actions, -1, 44, 0);
      add(actions, button("Save", 0, ink, () -> save(f)), 0, 44, 1);
      add(actions, button("Share", 0, ink, () -> open(f, true)), 0, 44, 1);
    }
  }

  void save(File f) {
    saving = f;
    String filename = "Keeproom-" + System.currentTimeMillis() + f.getName().substring(36);
    if (kind() == 2)
      for (int j = 0; j < list.length(); j++) {
        JSONObject x = list.optJSONObject(j);
        if (f.getName().equals(x.optString("id")))
          filename = new File(x.optString("name", filename)).getName();
      }
    startActivityForResult(
        new Intent(Intent.ACTION_CREATE_DOCUMENT)
            .putExtra(Intent.EXTRA_LOCAL_ONLY, !updates.enabled())
            .setType(getContentResolver().getType(Files.uri(f)))
            .putExtra(Intent.EXTRA_TITLE, filename),
        2);
  }

  void open(File f, boolean send) {
    Uri uri = Files.uri(f);
    String type = getContentResolver().getType(uri);
    Intent i =
        send
            ? new Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri)
            : new Intent(Intent.ACTION_VIEW).setDataAndType(uri, type);
    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    try {
      startActivity(send ? Intent.createChooser(i, "Share") : i);
    } catch (Exception e) {
      toast("No player available");
    }
  }

  void menu(View anchor, int i, JSONObject x, File f) {
    popup(
        anchor,
        x.has("out")
            ? new String[] {"Remove this reply", "Remove all replies…"}
            : kind() == 2
                ? new String[] {"Remove file"}
                : new String[] {
                  "Remove input", "Move up", "Move down", "Move to position…", "Reorder…"
                },
        k -> {
          if (!free()) return;
          if (k == 1 && x.has("out")) {
            removeReplies();
            return;
          }
          if (k == 0) removeItem(i, f);
          else if (k == 4) selectCard(i);
          else {
            ArrayList<Integer> slots = new ArrayList<>();
            for (int j = 0; j < list.length(); j++)
              if (!list.optJSONObject(j).has("out")) slots.add(j);
            int at = slots.indexOf(i);
            if (k < 3) move(slots, at, at + (k == 1 ? -1 : 1));
            else {
              EditText e = new EditText(this);
              e.setInputType(2);
              Sheet sheet = new Sheet("Position (1–" + slots.size() + ")");
              e.setTextColor(ink);
              add(sheet.body, e, -1, 56, 0);
              sheet.action(
                  "Move",
                  () -> {
                    try {
                      move(slots, at, Integer.parseInt(e.getText().toString()) - 1);
                    } catch (Exception ignored) {
                    }
                  });
              sheet.show();
            }
          }
        });
  }

  void move(ArrayList<Integer> s, int a, int b) {
    if (b < 0 || b >= s.size() || !free()) return;
    try {
      Object tmp = list.get(s.get(a));
      int step = a < b ? 1 : -1;
      while (a != b) {
        list.put(s.get(a), list.get(s.get(a + step)));
        a += step;
      }
      list.put(s.get(b), tmp);
      persist();
    } catch (Exception ignored) {
    }
  }

  void persist() {
    p.edit().putString(key, list.toString()).apply();
    render();
  }

  int kind() {
    return p.getInt("kind" + key, 0);
  }

  String[] types = {"Project", "Note", "Save"};
  FrameLayout sideClip;
  View projectOptions;
  int wideWidth;
  android.animation.ValueAnimator slideAnim;
  float startX, startY, startWidth;
  boolean tracking, dragging;

  void width(int x) {
    if (sideClip == null) return;
    ViewGroup.LayoutParams lp = sideClip.getLayoutParams();
    lp.width = Math.max(d(76), Math.min(wideWidth, x));
    sideClip.setLayoutParams(lp);
  }

  void slide(boolean close) {
    if (sideClip == null) return;
    if (slideAnim != null) slideAnim.cancel();
    collapsed = close;
    if (p.getBoolean("remember", true)) p.edit().putBoolean("collapsed", close).apply();
    if (projectOptions != null) projectOptions.setVisibility(close ? 0 : 8);
    slideAnim =
        android.animation.ValueAnimator.ofInt(sideClip.getWidth(), close ? d(76) : wideWidth);
    slideAnim.setDuration(215);
    slideAnim.setInterpolator(new android.view.animation.DecelerateInterpolator());
    slideAnim.addUpdateListener(a -> width((int) a.getAnimatedValue()));
    slideAnim.start();
  }

  float lastDownY;
  float dragStartY;

  public boolean dispatchTouchEvent(MotionEvent e) {
    if (studio != null && studio.swipe(e)) return true;
    if (e.getActionMasked() == MotionEvent.ACTION_DOWN) lastDownY = e.getRawY();
    int action = e.getActionMasked();
    float x = e.getX(), y = e.getY();
    if (action == 0) {
      tracking = false;
      dragging = false;
      if (sideClip != null
          && studio == null
          && p.getBoolean("collapse", true)
          && p.getBoolean("swipe", true)
          && !locked) {
        int[] pos = new int[2];
        sideClip.getLocationInWindow(pos);
        tracking =
            x >= pos[0]
                && x <= pos[0] + sideClip.getWidth() + d(12)
                && y >= pos[1]
                && y <= pos[1] + sideClip.getHeight();
        startX = x;
        startY = y;
        startWidth = sideClip.getWidth();
      }
    }
    if (tracking && sideClip != null) {
      float dx = x - startX, dy = y - startY;
      if (action == 2) {
        if (!dragging && Math.abs(dy) > d(10) && Math.abs(dy) > Math.abs(dx)) tracking = false;
        else if (!dragging && Math.abs(dx) > d(10) && Math.abs(dx) > Math.abs(dy) * 1.3) {
          if (slideAnim != null) slideAnim.cancel();
          dragging = true;
          MotionEvent cancel = MotionEvent.obtain(e);
          cancel.setAction(3);
          super.dispatchTouchEvent(cancel);
          cancel.recycle();
        }
        if (dragging) {
          width(Math.round(startWidth + dx));
          return true;
        }
      }
      if (dragging && (action == 1 || action == 3)) {
        dragging = false;
        tracking = false;
        slide(action == 3 || Math.abs(dx) < d(26) ? collapsed : dx < 0);
        return true;
      }
    }
    return super.dispatchTouchEvent(e);
  }

  boolean collapsed, authPending, locked;
  Intent incoming;

  void tint(Switch b) {
    int[][] states = {{android.R.attr.state_checked}, {}};
    b.setThumbTintList(
        new android.content.res.ColorStateList(states, new int[] {accent, mix(sub, ink, .32f)}));
    b.setTrackTintList(
        new android.content.res.ColorStateList(
            states, new int[] {mix(accent, bar, .55f), mix(sub, bar, .7f)}));
  }

  void switchRow(Sheet s, String name, String pref, boolean def) {
    Switch b = new Switch(this);
    tint(b);
    b.setText(name);
    b.setTextSize(16);
    b.setTextColor(ink);
    b.setPadding(d(10), 0, d(10), 0);
    b.setChecked(p.getBoolean(pref, def));
    add(s.body, b, -1, 54, 0);
    b.setOnCheckedChangeListener((v, value) -> {
      if (pref.equals("lock")) {
        if (s.retain) settingsPanel.open(4);
        authenticate(() -> {
          p.edit().putBoolean("lock", value).apply();
          secure();
          if (value) s.dialog.getWindow().addFlags(8192);
          else s.dialog.getWindow().clearFlags(8192);
          if (s.retain) settingsPanel.open(4);
        });
        return;
      }
      p.edit().putBoolean(pref, value).apply();
      if (pref.equals("network")) updates.network(value);
      if (pref.equals("updateChecks") && !value) updates.cancel();
      if (pref.equals("notify") && value) notifications();
      if (pref.equals("remember") && !value) p.edit().remove("collapsed").apply();
      if (pref.equals("collapse")) {
        collapsed = false;
        p.edit().putBoolean("collapsed", false).apply();
        render();
      }
    });
  }

  void notifications() {
    if (Build.VERSION.SDK_INT >= 33
        && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0)
      requestPermissions(new String[] {"android.permission.POST_NOTIFICATIONS"}, 78);
  }

  void secure() {
    if (p.getBoolean("lock", false)) getWindow().addFlags(8192);
    else getWindow().clearFlags(8192);
  }

  void authenticate(Runnable done) {
    if (authPending) return;
    authPending = true;
    try {
      new android.hardware.biometrics.BiometricPrompt.Builder(this)
          .setTitle("Unlock Keeproom")
          .setDeviceCredentialAllowed(true)
          .build()
          .authenticate(
              new CancellationSignal(),
              getMainExecutor(),
              new android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
                public void onAuthenticationSucceeded(
                    android.hardware.biometrics.BiometricPrompt.AuthenticationResult r) {
                  authPending = false;
                  done.run();
                }

                public void onAuthenticationError(int code, CharSequence msg) {
                  authPending = false;
                  toast(msg.toString());
                  if (locked) finish();
                }
              });
    } catch (Exception ex) {
      authPending = false;
      toast("Set up a device lock first");
      if (locked) finish();
    }
  }

  protected void onStop() {
    super.onStop();
    if (openPopup != null) openPopup.dismiss();
    if (p.getBoolean("lock", false) && !authPending) {
      locked = true;
      getWindow().getDecorView().setVisibility(View.INVISIBLE);
      for (Dialog d : new ArrayList<>(dialogs)) d.dismiss();
    }
  }

  protected void onResume() {
    super.onResume();
    resumed = true;
    updates.resume();
    secure();
    if (locked)
      authenticate(() -> {
        locked = false;
        updates.resume();
        getWindow().getDecorView().setVisibility(View.VISIBLE);
        if (incoming != null) {
          Intent i = incoming;
          incoming = null;
          receive(i);
        }
      });
  }

  HashSet<Dialog> dialogs = new HashSet<>();

  void privacy() {
    tab = 4;
    settings();
  }

  void backup(Sheet s) {
    if (collecting) {
      s.row("Finish collecting files first", sub, () -> {});
      return;
    }
    switchRow(s, "Include merged replies", "backupReplies", true);
    mediaChoice(s, "Save locally", "Choose a folder on this device.", () -> zip(true));
    mediaChoice(
        s,
        "Save to cloud",
        "Choose a connected provider in the file picker. Requires Network access.",
        () -> zip(false));
    switchRow(s, "Restore preferences too", "restorePrefs", false);
    mediaChoice(
        s,
        "Restore ZIP",
        "Add copies to the library. Existing items are kept.",
        () ->
            startActivityForResult(
                new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .putExtra(Intent.EXTRA_LOCAL_ONLY, !updates.enabled())
                    .setType("*/*")
                    .addCategory(Intent.CATEGORY_OPENABLE),
                61));
    TextView note =
        label(
            "Open the standard ZIP on a PC or in a ZIP app. Anyone with the archive can read its"
                + " files. Store it somewhere private.",
            14,
            sub);
    note.setMaxLines(6);
    add(s.body, note, -1, -2, 0);
  }

  void zip(boolean local) {
    if (!local && !updates.enabled()) {
      confirm(
          "Cloud saves are offline",
          "Enable Network access to choose a cloud provider, or use Save locally.",
          "Review settings",
          () -> settingsPanel.open(4));
      return;
    }
    Intent i =
        new Intent(Intent.ACTION_CREATE_DOCUMENT)
            .setType("application/zip")
            .addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(Intent.EXTRA_LOCAL_ONLY, local)
            .putExtra(
                Intent.EXTRA_TITLE,
                "Keeproom-"
                    + new java.text.SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(new Date())
                    + ".zip");
    if (local)
      i.putExtra(
          android.provider.DocumentsContract.EXTRA_INITIAL_URI,
          Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADownload"));
    else toast("Open the file picker sidebar and select your cloud account.");
    startActivityForResult(i, 60);
  }

  void archive(Uri uri, boolean restore) {
    if (!free() || uri == null || !"content".equals(uri.getScheme())) return;
    Job.status = restore ? "Checking backup…" : "Preparing ZIP…";
    Job.busy = true;
    startForegroundService(
        new Intent(this, Job.class)
            .setAction(restore ? "restore" : "backup")
            .setData(uri)
            .addFlags(restore ? 1 : 2)
            .putExtra("key", key));
  }

  String sizeLabel(long bytes) {
    return android.text.format.Formatter.formatFileSize(this, bytes);
  }

  void storage(Sheet s) {
    if (collecting) {
      s.row("Finish collecting files first", sub, () -> {});
      return;
    }
    long total = 0;
    ArrayList<JSONObject> big = new ArrayList<>();
    for (int i = 0; i < rooms.length(); i++) {
      String id = rooms.optString(i);
      long size = 0;
      try {
        JSONArray a = new JSONArray(p.getString(id, "[]"));
        for (int j = 0; j < a.length(); j++) {
          JSONObject x = a.getJSONObject(j);
          if (!x.has("id")) continue;
          long bytes = new File(getFilesDir(), x.getString("id")).length();
          size += bytes;
          big.add(x.put("owner", id).put("bytes", bytes));
        }
      } catch (Exception ignored) {
      }
      total += size;
      s.row(
          name(id) + "    ·    " + sizeLabel(size),
          ink,
          () -> {
            select(id, null);
            settingsPanel.open(5);
          });
    }
    add(s.body, label("Private files    ·    " + sizeLabel(total), 15, accent), -1, 42, 0);
    s.row(
        "Review largest files",
        ink,
        () -> {
          Sheet t = new Sheet("Largest files");
          big.sort((a, b) -> Long.compare(b.optLong("bytes"), a.optLong("bytes")));
          for (JSONObject x : big.subList(0, Math.min(50, big.size()))) {
            String id = x.optString("owner");
            t.row(
                sizeLabel(x.optLong("bytes"))
                    + "   ·   "
                    + name(id)
                    + "   ·   "
                    + x.optString("name"),
                ink,
                () ->
                    confirm(
                        "Remove private copy?",
                        "This file will be removed from "
                            + name(id)
                            + ". Saved exports stay in place.",
                        "Remove",
                        () -> removeById(id, x.optString("id"))));
          }
          t.show();
        });
    s.row(
        "Clear cache",
        ink,
        () -> {
          cleanCache();
          toast("Cache cleared");
        });
    s.row(
        "Review saved downloads",
        ink,
        () -> startActivity(new Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS)));
    s.row(
        "Reset Keeproom",
        0xffde5259,
        () ->
            confirm(
                "Erase the entire library?",
                "All app data, drafts and settings will be erased. Files saved outside the app"
                    + " remain. This cannot be undone.",
                "Continue",
                () ->
                    confirm(
                        "Reset permanently?",
                        "Make a ZIP backup first if you want to keep this library.",
                        "Erase all app data",
                        () -> {
                          if (free())
                            getSystemService(ActivityManager.class).clearApplicationUserData();
                        })));
  }

  void cleanCache() {
    if (Job.busy) return;
    File[] temp = getCacheDir().listFiles();
    if (temp != null) for (File f : temp) if (f.isFile()) f.delete();
  }

  void removeById(String id, String file) {
    if (!free()) return;
    try {
      JSONArray a = new JSONArray(p.getString(id, "[]"));
      for (int j = 0; j < a.length(); j++)
        if (file.equals(a.getJSONObject(j).optString("id"))) {
          a.remove(j);
          if (p.edit().putString(id, a.toString()).commit()) new File(getFilesDir(), file).delete();
          render();
          return;
        }
    } catch (Exception x) {
      toast("Removal failed");
    }
  }

  String sharedText, draftText = "";

  void noteShare(String text) {
    Sheet s = new Sheet("Send text to");
    for (int j = 0; j < rooms.length(); j++) {
      String id = rooms.optString(j);
      if (p.getInt("kind" + id, 0) > 0)
        s.row(
            name(id),
            ink,
            () -> {
              select(id, null);
              compose(text);
            });
    }
    for (int t = 1; t <= 2; t++) {
      int type = t;
      s.row(
          "New " + types[t],
          accent,
          () -> {
            sharedText = text;
            rename("", null, type);
          });
    }
    s.show();
  }

  EditText writer;

  void compose(String text) {
    if (writer != null && kind() > 0) {
      writer.setText(text);
      writer.setSelection(text.length());
    }
  }

  void unavailable() {
    Sheet s = new Sheet("Link previews unavailable");
    TextView tip =
        label(
            "Network access is off. You can still save the link or turn on access in Settings under"
                + " Privacy & network.",
            15,
            sub);
    tip.setMaxLines(6);
    add(s.body, tip, -1, -2, 0);
    s.row("Keep offline", ink, () -> {});
    s.action("Privacy & network", this::privacy);
    s.show();
  }

  void composer(LinearLayout right) {
    LinearLayout barRow = box(0, bar);
    add(right, barRow, -1, -2, 0);
    barRow.setPadding(d(10), d(8), d(10), d(8));
    if (kind() == 2) {
      Glyph attach = new Glyph(false);
      attach.setContentDescription("Attach any file");
      attach.setOnClickListener(v -> pick());
      add(barRow, attach, 46, 46, 0);
    }
    writer = new EditText(this);
    writer.setTextColor(ink);
    writer.setBackground(round(panel, 22));
    writer.setPadding(d(16), d(10), d(16), d(10));
    writer.setTextSize(16);
    writer.setMaxLines(5);
    writer.setHint("Message or link");
    writer.setHintTextColor(sub);
    writer.setMinHeight(d(46));
    add(barRow, writer, 0, -2, 1);
    EditText current = writer;
    current.addTextChangedListener(
        new android.text.TextWatcher() {
          boolean warned;

          public void beforeTextChanged(CharSequence s, int a, int b, int c) {}

          public void afterTextChanged(android.text.Editable s) {}

          public void onTextChanged(CharSequence s, int a, int before, int count) {
            if (s.length() == 0) warned = false;
            if (count > 4
                && !warned
                && !p.getBoolean("network", false)
                && !Links.find(s.toString()).isEmpty()) {
              warned = true;
              unavailable();
            }
          }
        });
    gap(barRow, 8);
    add(
        barRow,
        button(
            "Send",
            accent,
            on(),
            () -> {
              String value = current.getText().toString().trim();
              if (value.isEmpty() || !free()) return;
              try {
                String id = UUID.randomUUID().toString(), room = key, link = Links.find(value);
                JSONObject x =
                    new JSONObject()
                        .put("type", "text")
                        .put("text", value)
                        .put("uid", id)
                        .put("time", System.currentTimeMillis());
                list.put(x);
                persist();
                if (!link.isEmpty() && p.getBoolean("network", false))
                  new Thread(
                          () -> {
                            String title = Links.title(link, p);
                            if (title.isEmpty()) return;
                            runOnUiThread(() -> {
                              try {
                                if (!p.getBoolean("network", false) || Job.busy) return;
                                JSONArray a = new JSONArray(p.getString(room, "[]"));
                                for (int i = 0; i < a.length(); i++)
                                  if (id.equals(a.getJSONObject(i).optString("uid"))) {
                                    a.getJSONObject(i).put("title", title);
                                    p.edit().putString(room, a.toString()).apply();
                                    if (key.equals(room) && writer != null) {
                                      String draft = writer.getText().toString();
                                      render();
                                      compose(draft);
                                    }
                                    break;
                                  }
                              } catch (Exception ignored) {
                              }
                            });
                          })
                      .start();
              } catch (Exception e) {
                toast("Message could not be saved");
              }
            }),
        80,
        46,
        0);
  }

  void textCard(int i, JSONObject x, LinearLayout card) {
    String value = x.optString("text"), link = Links.find(value);
    if (!link.isEmpty()) {
      TextView preview =
          label(
              (x.has("title") ? x.optString("title") + "\n" : "") + Uri.parse(link).getHost(),
              14,
              accent);
      preview.setBackground(round(panel, 12));
      add(card, preview, -1, -2, 0);
    }
    TextView body = label(value, 16, ink);
    body.setMaxLines(Integer.MAX_VALUE);
    body.setTextIsSelectable(true);
    body.setAutoLinkMask(0);
    body.setLinkTextColor(accent);
    body.setText(value);
    android.text.SpannableString linked = new android.text.SpannableString(value);
    android.text.util.Linkify.addLinks(linked, android.text.util.Linkify.WEB_URLS);
    for (android.text.style.URLSpan old :
        linked.getSpans(0, linked.length(), android.text.style.URLSpan.class)) {
      int start = linked.getSpanStart(old), end = linked.getSpanEnd(old);
      linked.removeSpan(old);
      linked.setSpan(
          new android.text.style.ClickableSpan() {
            public void onClick(View v) {
              if (updates.enabled()) old.onClick(v);
              else unavailable();
            }
          },
          start,
          end,
          33);
    }
    body.setText(linked);
    body.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
    add(card, body, -1, -2, 0);
    LinearLayout bottom = box(0, 0);
    add(card, bottom, -1, 42, 0);
    add(
        bottom,
        label(
            java.text.DateFormat.getDateTimeInstance(3, 3).format(new Date(x.optLong("time"))),
            12,
            sub),
        0,
        40,
        1);
    MenuIcon v = new MenuIcon(2);
    add(bottom, v, 44, 42, 0);
    v.setOnClickListener(a ->
        popup(
            a,
            new String[] {"Copy", "Share", "Remove"},
            k -> {
              if (k == 0)
                getSystemService(ClipboardManager.class)
                    .setPrimaryClip(ClipData.newPlainText("Message", value));
              else if (k == 1)
                startActivity(
                    Intent.createChooser(
                        new Intent(Intent.ACTION_SEND)
                            .setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, value),
                        "Share"));
              else removeItem(i, null);
            }));
  }

  LinkedHashSet<Integer> selected = new LinkedHashSet<>();
  ArrayList<View> cards = new ArrayList<>();
  ArrayList<Integer> indices = new ArrayList<>();
  String undoKey, undoBefore, undoAfter;
  LinearLayout normalBar, orderBar;
  TextView dragTitle;
  int target = -1;
  View marked;
  PopupWindow openPopup;

  void place(PopupWindow window, View anchor) {
    int[] xy = new int[2], origin = new int[2];
    anchor.getLocationInWindow(xy);
    root.getLocationInWindow(origin);
    int margin = d(5),
        top = origin[1] + root.getPaddingTop() + margin,
        bottom = origin[1] + root.getHeight() - root.getPaddingBottom() - margin;
    int below = bottom - xy[1] - anchor.getHeight() - margin, above = xy[1] - top - margin;
    int h = window.getHeight();
    boolean up = h > below && above > below;
    h = Math.min(h, Math.max(d(48), up ? above : below));
    window.setHeight(h);
    int width = Math.min(window.getWidth(), root.getWidth() - 2 * margin);
    window.setWidth(width);
    int left =
        Math.max(
            origin[0] + margin,
            Math.min(
                origin[0] + root.getWidth() - width - margin, xy[0] + anchor.getWidth() - width));
    int y = up ? xy[1] - margin - h : xy[1] + anchor.getHeight() + margin;
    openPopup = window;
    window.showAtLocation(root, Gravity.TOP | Gravity.LEFT, left, y);
  }

  void popup(View anchor, String[] labels, java.util.function.IntConsumer fn) {
    LinearLayout stack = box(1, bar);
    stack.setBackground(round(mix(bar, panel, .24f), 18));
    stack.setPadding(d(6), d(6), d(6), d(6));
    ScrollView wrap = new ScrollView(this);
    wrap.addView(stack);
    int height =
        Math.min(
            d(12 + labels.length * 49), Math.max(d(110), anchor.getRootView().getHeight() - d(90)));
    PopupWindow pop = new PopupWindow(wrap, d(278), height, true);
    pop.setElevation(d(15));
    pop.setOutsideTouchable(true);
    pop.setBackgroundDrawable(new ColorDrawable(0));
    for (int j = 0; j < labels.length; j++) {
      int k = j;
      boolean danger = labels[j].startsWith("Remove");
      LinearLayout row = box(0, 0);
      add(stack, row, -1, 49, 0);
      if (danger) add(row, new MenuIcon(1), 38, 44, 0);
      else gap(row, 6);
      TextView text = label(labels[j], 15, danger ? 0xffdb5157 : ink);
      text.setSingleLine();
      text.setAutoSizeTextTypeUniformWithConfiguration(
          12, 15, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
      add(row, text, 0, -1, 1);
      row.setBackground(
          new RippleDrawable(
              android.content.res.ColorStateList.valueOf(mix(bar, ink, .14f)),
              null,
              round(Color.WHITE, 12)));
      row.setOnClickListener(v -> {
        pop.dismiss();
        fn.accept(k);
      });
    }
    if (anchor instanceof Glyph) {
      anchor.animate().rotation(180).setDuration(120).start();
      pop.setOnDismissListener(() -> anchor.animate().rotation(0).setDuration(120).start());
    }
    place(pop, anchor);
  }

  void removeItem(int i, File f) {
    String room = key;
    JSONObject original = list.optJSONObject(i);
    Runnable run =
        () -> {
          if (!free() || !room.equals(key) || list.optJSONObject(i) != original) return;
          list.remove(i);
          persist();
          if (f != null) f.delete();
        };
    if (p.getBoolean("confirm", true))
      confirm(
          "Remove this item?",
          "Only the private copy in this library will be removed.",
          "Remove",
          run);
    else run.run();
  }

  void selectCard(int i) {
    if (!free() || collecting) return;
    if (!selected.add(i)) selected.remove(i);
    highlight();
  }

  void highlight() {
    if (orderBar == null) return;
    boolean active = !selected.isEmpty();
    normalBar.setVisibility(active ? 8 : 0);
    orderBar.setVisibility(active ? 0 : 8);
    dragTitle.setText("Drag   ·   " + selected.size());
    for (int j = 0; j < cards.size(); j++) {
      boolean chosen = selected.contains(indices.get(j));
      GradientDrawable g = round(chosen ? mix(bubble, accent, .22f) : bubble, 16);
      if (chosen) g.setStroke(d(2), accent);
      cards.get(j).setBackground(g);
    }
  }

  void bind(int i, View card, View play, View more) {
    cards.add(card);
    indices.add(i);
    View.OnLongClickListener hold =
        v -> {
          if (!free() || collecting) return true;
          if (!selected.contains(i)) selectCard(i);
          beginDrag(card);
          return true;
        };
    card.setOnLongClickListener(hold);
    if (play != null) play.setOnLongClickListener(hold);
  }

  void beginDrag(View card) {
    if (selected.isEmpty()) return;
    int[] location = new int[2];
    scroll.getLocationOnScreen(location);
    dragStartY = lastDownY - location[1];
    TextView badge = button("Move   ·   " + selected.size(), accent, on(), () -> {});
    badge.measure(
        View.MeasureSpec.makeMeasureSpec(d(140), 1073741824),
        View.MeasureSpec.makeMeasureSpec(d(48), 1073741824));
    badge.layout(0, 0, d(140), d(48));
    card.startDragAndDrop(
        ClipData.newPlainText("Order", ""), new View.DragShadowBuilder(badge), this, 0);
  }

  int insertion(float y) {
    int at = 0;
    for (View v : cards) {
      View row = (View) v.getParent();
      if (y + scroll.getScrollY() < row.getTop() + row.getHeight() / 2f) break;
      at++;
    }
    return at;
  }

  void orderBar(LinearLayout right, LinearLayout foot) {
    normalBar = foot;
    orderBar = box(0, bar);
    add(right, orderBar, -1, 64, 0);
    gap(orderBar, 8);
    add(
        orderBar,
        button(
            "Cancel",
            panel,
            ink,
            () -> {
              selected.clear();
              highlight();
            }),
        88,
        46,
        0);
    gap(orderBar, 10);
    LinearLayout split = box(0, 0);
    split.setBackground(round(accent, 24));
    add(orderBar, split, 0, 46, 1);
    dragTitle =
        button(
            "Drag",
            0,
            on(),
            () -> toast("Hold any selected card and drag it to the highlighted position."));
    dragTitle.setOnLongClickListener(v -> {
      beginDrag(v);
      return true;
    });
    add(split, dragTitle, 0, 46, 1);
    Glyph caret = new Glyph(true);
    add(split, caret, 50, 46, 0);
    gap(orderBar, 12);
    caret.setContentDescription("Reorder options");
    caret.setOnClickListener(v ->
        popup(
            v,
            new String[] {
              "Send after number…",
              "Move to beginning",
              "Move to end",
              "Reverse selection",
              "Suggest by number"
            },
            k -> {
              if (k == 0) number();
              else if (k == 4) suggest();
              else reorder(k == 1 ? 0 : k == 2 ? indices.size() : -1);
            }));
    scroll.setOnDragListener((v, e) -> {
      if (e.getLocalState() != this) return false;
      int action = e.getAction();
      if (action == DragEvent.ACTION_DRAG_LOCATION) {
        float y = e.getY();
        if (Math.abs(y - dragStartY) < d(10)) return true;
        if (y < d(70)) scroll.scrollBy(0, -d(18));
        else if (y > scroll.getHeight() - d(70)) scroll.scrollBy(0, d(18));
        int at = insertion(y);
        if (at != target) {
          if (marked != null) marked.setBackground(null);
          target = at;
          View row = (View) cards.get(Math.min(at, cards.size() - 1)).getParent();
          marked =
              at == 0
                  ? row
                  : chat.getChildAt(chat.indexOfChild((View) cards.get(at - 1).getParent()) + 1);
          marked.setBackground(round(mix(bg, accent, .65f), 5));
        }
      }
      if (action == DragEvent.ACTION_DROP && Math.abs(e.getY() - dragStartY) >= d(10)) {
        int at = insertion(e.getY());
        handler.post(() -> reorder(at));
      }
      if (action == DragEvent.ACTION_DRAG_ENDED) {
        if (marked != null) marked.setBackground(null);
        marked = null;
        target = -1;
      }
      return true;
    });
    highlight();
    if (key.equals(undoKey) && list.toString().equals(undoAfter))
      add(
          foot,
          undoButton(() -> {
            if (free()) {
              p.edit().putString(key, undoBefore).apply();
              undoKey = null;
              render();
            }
          }),
          44,
          44,
          0);
  }

  View undoButton(Runnable action) {
    View icon =
        new View(this) {
          final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
          final Path arrow = new Path();

          {
            paint.setColor(ink);
            arrow.moveTo(2, 6.5f);
            arrow.lineTo(8.5f, 1.5f);
            arrow.lineTo(8.5f, 5);
            arrow.lineTo(14, 5);
            arrow.cubicTo(25, 5, 25, 21, 14, 21);
            arrow.lineTo(3, 21);
            arrow.lineTo(3, 18);
            arrow.lineTo(14, 18);
            arrow.cubicTo(20.8f, 18, 20.8f, 8, 14, 8);
            arrow.lineTo(8.5f, 8);
            arrow.lineTo(8.5f, 11.5f);
            arrow.close();
          }

          protected void onDraw(Canvas canvas) {
            float scale = Math.min(getWidth(), getHeight()) / 46f;
            canvas.translate(getWidth() / 2f - 12 * scale, getHeight() / 2f - 12 * scale);
            canvas.scale(scale, scale);
            canvas.drawPath(arrow, paint);
          }
        };
    icon.setContentDescription("Undo");
    icon.setTooltipText("Undo");
    icon.setFocusable(true);
    icon.setBackground(
        new RippleDrawable(
            android.content.res.ColorStateList.valueOf(bubble), round(panel, 24), null));
    icon.setOnClickListener(v -> action.run());
    return icon;
  }

  void number() {
    int max = indices.size() - selected.size();
    Sheet s = new Sheet("Send after number");
    EditText e = new EditText(this);
    e.setInputType(2);
    e.setTextColor(ink);
    e.setHintTextColor(sub);
    e.setHint("0 to " + max);
    add(s.body, e, -1, 54, 0);
    TextView note = label("Enter 18 to start at position 19. Use 0 for the beginning.", 14, sub);
    add(s.body, note, -1, 62, 0);
    s.action(
        "Move",
        () -> {
          try {
            int n = Integer.parseInt(e.getText().toString());
            if (n >= 0 && n <= max) {
              applyOrder(n);
              return;
            }
          } catch (Exception ignored) {
          }
          toast("Choose a number from 0 to " + max);
        });
    s.show();
  }

  void reorder(int gap) {
    if (gap >= 0) {
      int count = 0;
      for (int k = 0; k < gap; k++) if (!selected.contains(indices.get(k))) count++;
      gap = count;
    }
    applyOrder(gap);
  }

  void applyOrder(int pos) {
    if (!free() || selected.isEmpty()) return;
    try {
      ArrayList<Object> chosen = new ArrayList<>(), rest = new ArrayList<>();
      for (int i : indices) (selected.contains(i) ? chosen : rest).add(list.get(i));
      undoKey = key;
      undoBefore = list.toString();
      if (pos < 0) {
        Collections.reverse(chosen);
        int k = 0;
        for (int i : indices) if (selected.contains(i)) list.put(i, chosen.get(k++));
      } else {
        rest.addAll(pos, chosen);
        for (int j = 0; j < indices.size(); j++) list.put(indices.get(j), rest.get(j));
      }
      undoAfter = list.toString();
      selected.clear();
      persist();
      int row = Math.max(0, pos);
      scroll.post(() -> {
        if (row < cards.size()) scroll.scrollTo(0, ((View) cards.get(row).getParent()).getTop());
      });
    } catch (Exception ex) {
      toast("Could not reorder");
      render();
    }
  }

  void suggest() {
    Numbers.run(this);
  }
}
