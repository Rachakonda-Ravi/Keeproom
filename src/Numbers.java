package in.omkar.merge;

import android.graphics.*;
import java.io.File;
import java.util.*;
import org.json.*;

class Numbers {
  static class Shape {
    long[] bits = new long[24];
    float aspect;
    int n;

    Shape(Bitmap b, int l, int t, int r, int d, boolean light, int threshold) {
      aspect = (r - l + 1f) / (d - t + 1);
      for (int y = 0; y < 24; y++)
        for (int x = 0; x < 56; x++)
          if (test(b, l + (r - l) * x / 55, t + (d - t) * y / 23, light, threshold))
            bits[y] |= 1L << x;
    }

    int diff(Shape a) {
      if (Math.abs(Math.log(aspect / a.aspect)) > .20) return 5000;
      int result = 0;
      for (int i = 0; i < 24; i++) result += Long.bitCount(bits[i] ^ a.bits[i]);
      return result;
    }
  }

  static boolean test(Bitmap b, int x, int y, boolean light, int threshold) {
    int c = b.getPixel(x, y);
    return ((Color.red(c) * 3 + Color.green(c) * 6 + Color.blue(c)) / 10 > threshold) == light;
  }

  static Shape extract(Bitmap b, int x0, int x1, int y0, int y1, boolean light, int threshold) {
    int left = x1, right = -1, top = y1, bottom = -1;
    for (int y = y0; y < y1; y++) {
      boolean found = false;
      for (int x = x0; x < x1; x++)
        if (test(b, x, y, light, threshold)) {
          left = Math.min(left, x);
          right = Math.max(right, x);
          top = Math.min(top, y);
          bottom = y;
          found = true;
        }
      if (!found && bottom - top >= 9) break;
    }
    if (bottom - top < 9 || right - left < 2 || right - left > 7 * (bottom - top)) return null;
    return new Shape(b, left, top, right, bottom, light, threshold);
  }

  static ArrayList<Shape> patterns = new ArrayList<>();

  static void template(int n, String str, Paint p, Bitmap b) {
    b.eraseColor(Color.BLACK);
    new Canvas(b).drawText(str, 5, 66, p);
    Shape s =
        extract(b, 0, Math.min(b.getWidth(), (int) p.measureText(str) + 18), 0, 96, true, 128);
    if (s != null) {
      s.n = n;
      patterns.add(s);
    }
  }

  static synchronized void init() {
    if (!patterns.isEmpty()) return;
    Bitmap b = Bitmap.createBitmap(600, 96, Bitmap.Config.ARGB_8888);
    Paint p = new Paint(1);
    p.setTextSize(52);
    p.setColor(Color.WHITE);
    for (Typeface type : new Typeface[] {Typeface.DEFAULT, Typeface.DEFAULT_BOLD, Typeface.SERIF}) {
      p.setTypeface(type);
      for (int n = 1; n <= 100; n++)
        for (char zero : new char[] {'0', '०', '౦'}) {
          String str = "";
          for (char c : ("" + n).toCharArray()) str += (char) (zero + c - '0');
          template(n, str, p, b);
        }
      for (String line :
          new String[] {
            "First Second Third Fourth Fifth Sixth Seventh Eighth Ninth Tenth",
            "प्रथम द्वितीय तृतीय चतुर्थ पंचम षष्ठ सप्तम अष्टम नवम दशम",
            "पहला दूसरा तीसरा चौथा पाँचवाँ छठा सातवाँ आठवाँ नौवाँ दसवाँ",
            "ప్రథమ ద్వితీయ తృతీయ చతుర్థ పంచమ షష్ఠ సప్తమ అష్టమ నవమ దశమ",
            "మొదటి రెండవ మూడవ నాలుగవ ఐదవ ఆరవ ఏడవ ఎనిమిదవ తొమ్మిదవ పదవ",
            "Pratham Dwitiya Tritiya"
          }) {
        int n = 1;
        for (String word : line.split(" ")) template(n++, word, p, b);
      }
    }
    b.recycle();
  }

  static int identify(Bitmap b) {
    int w = b.getWidth(), h = b.getHeight(), answer = 0;
    for (int[] area :
        new int[][] {
          {0, w / 5, 0, h / 5}, {w * 4 / 5, w, 0, h / 5}, {0, w, 0, h / 4}, {0, w, h * 4 / 5, h}
        }) {
      for (boolean light : new boolean[] {false, true}) {
        Shape s = extract(b, area[0], area[1], area[2], area[3], light, 128);
        if (s == null) continue;
        int[] scores = new int[101];
        Arrays.fill(scores, 5000);
        for (Shape a : patterns) scores[a.n] = Math.min(scores[a.n], s.diff(a));
        int best = 0, next = 0;
        for (int j = 1; j <= 100; j++)
          if (scores[j] < scores[best]) {
            next = best;
            best = j;
          } else if (scores[j] < scores[next]) next = j;
        if (scores[best] < 125 && scores[next] - scores[best] > 52) {
          if (answer != 0 && best != answer) return 0;
          answer = best;
        }
      }
    }
    return answer;
  }

  static void run(Main m) {
    ArrayList<String> photos = new ArrayList<>();
    int chosen = -1;
    int step = 1;
    for (int i : m.indices) {
      JSONObject x = m.list.optJSONObject(i);
      if ("image".equals(x.optString("type"))) {
        if (m.selected.contains(i)) {
          if (chosen >= 0) {
            m.toast("Select one photo with its optional audio");
            return;
          }
          chosen = photos.size();
        }
        photos.add(x.optString("id"));
      } else step = 2;
    }
    if (chosen < 0
        || photos.size() < 3
        || photos.size() > 100
        || m.indices.size() != step * photos.size()
        || m.selected.size() != step) {
      m.toast("Select one photo, including its audio for paired slides.");
      return;
    }
    for (int i = 0; i < m.indices.size(); i++)
      if ((i % step == 0)
              != ("image".equals(m.list.optJSONObject(m.indices.get(i)).optString("type")))
          || m.selected.contains(m.indices.get(i)) != (i / step == chosen)) {
        m.toast("Use a consecutive photo and audio pair.");
        return;
      }
    int from = chosen, stride = step;
    String room = m.key;
    Object list = m.list;
    Set<Integer> sel = new HashSet<>(m.selected);
    m.toast("Checking printed numbers offline…");
    new Thread(
            () -> {
              try {
                init();
                int n = read(m, photos.remove(from));
                int dest = n - 1;
                if (n < 1 || n > photos.size() + 1 || dest == from) throw new Exception();
                int start = Math.max(0, Math.min(photos.size() - 2, dest - 1));
                for (int j = start; j < start + 2; j++)
                  if (read(m, photos.get(j)) != (j < dest ? j + 1 : j + 2)) throw new Exception();
                m.runOnUiThread(() -> {
                  if (room.equals(m.key) && list == m.list && sel.equals(m.selected))
                    m.confirm(
                        "Move to slide " + n + "?",
                        "The printed number and two nearby slides agree. Check the order before"
                            + " exporting.",
                        "Move",
                        () -> {
                          if (list == m.list && sel.equals(m.selected)) m.applyOrder(dest * stride);
                        });
                });
              } catch (Exception ex) {
                m.runOnUiThread(() -> m.toast("No confident match. Order unchanged."));
              }
            })
        .start();
  }

  static int read(Main m, String file) throws Exception {
    Bitmap b = Engine.bitmap(new File(m.getFilesDir(), file), 900);
    try {
      return identify(b);
    } finally {
      b.recycle();
    }
  }
}
