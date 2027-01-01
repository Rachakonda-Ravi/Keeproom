package in.omkar.merge;

import android.content.*;
import android.net.Uri;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import org.json.*;

class Archive {
  static final String[] fields = {
    "kind", "palette", "paper", "merge", "effect", "quality", "ratio", "duration"
  };
  static final int[] limits = {3, 8, 8, 3, 12, 3, 4, 6};
  static final String[] defaults = {
    "newMerge", "newEffect", "qualityDefault", "ratioDefault", "durationDefault", "allPalette"
  };
  static final int[] bounds = {3, 12, 3, 4, 6, 8};
  static final String[] switches = {
    "global",
    "collapse",
    "swipe",
    "remember",
    "notify",
    "awake",
    "clean",
    "normalize",
    "confirm",
    "editorIcons",
    "editorNames",
    "studioMediaHidden",
    "studioPreviewHidden"
  };

  static void check(boolean ok) throws IOException {
    if (!ok) throw new IOException("Invalid or incomplete Keeproom backup");
  }

  static void copy(InputStream in, OutputStream out, long limit) throws Exception {
    byte[] b = new byte[131072];
    int n;
    long total = 0;
    while ((n = in.read(b)) != -1) {
      total += n;
      if (total > limit) throw new IOException("Storage or backup size limit reached");
      out.write(b, 0, n);
    }
  }

  static void write(Context c, SharedPreferences p, Uri uri, boolean replies) throws Exception {
    JSONArray rooms = new JSONArray(p.getString("rooms", "[]")), data = new JSONArray();
    JSONObject meta = new JSONObject().put("format", 1).put("library", data);
    Map<String, ?> all = p.getAll();
    for (String k : defaults) if (all.containsKey(k)) meta.put(k, all.get(k));
    for (String k : switches) if (all.containsKey(k)) meta.put(k, all.get(k));
    ArrayList<File> files = new ArrayList<>();
    for (int i = 0; i < rooms.length(); i++) {
      String id = rooms.getString(i);
      JSONObject item = new JSONObject().put("name", p.getString("name" + id, ""));
      data.put(item);
      for (String field : fields)
        if (all.containsKey(field + id)) item.put(field, all.get(field + id));
      JSONArray list = new JSONArray(p.getString(id, "[]")), saved = new JSONArray();
      item.put("items", saved);
      for (int j = 0; j < list.length(); j++) {
        JSONObject x = list.getJSONObject(j);
        if (!replies && x.has("out")) continue;
        saved.put(x);
        if (!x.has("id")) continue;
        File f = new File(c.getFilesDir(), x.getString("id"));
        check(f.isFile());
        x.put("bytes", f.length());
        files.add(f);
      }
      if (p.contains("draft" + id))
        item.put("draft", new JSONObject(p.getString("draft" + id, "{}")));
    }
    byte[] json = meta.toString().getBytes(StandardCharsets.UTF_8);
    check(json.length <= 16777216);
    try (ZipOutputStream z =
        new ZipOutputStream(
            new BufferedOutputStream(c.getContentResolver().openOutputStream(uri, "wt")))) {
      z.setLevel(1);
      z.putNextEntry(new ZipEntry("library.json"));
      z.write(json);
      z.closeEntry();
      z.setLevel(0);
      int count = 0;
      for (File f : files) {
        Job.status = "Backing up " + (++count) + " / " + files.size();
        z.putNextEntry(new ZipEntry("files/" + f.getName()));
        try (InputStream in = new FileInputStream(f)) {
          copy(in, z, f.length());
        }
        z.closeEntry();
      }
      z.putNextEntry(new ZipEntry("complete"));
      z.closeEntry();
    }
  }

  static void restore(Context c, SharedPreferences p, Uri uri, boolean prefs) throws Exception {
    ArrayList<File> created = new ArrayList<>();
    boolean ok = false;
    try (ZipInputStream z =
        new ZipInputStream(new BufferedInputStream(c.getContentResolver().openInputStream(uri)))) {
      check(z.getNextEntry().getName().equals("library.json"));
      ByteArrayOutputStream buf = new ByteArrayOutputStream();
      copy(z, buf, 16777216);
      JSONObject meta = new JSONObject(buf.toString("UTF-8"));
      check(meta.getInt("format") == 1);
      JSONArray data = meta.getJSONArray("library"),
          rooms = new JSONArray(p.getString("rooms", "[]"));
      check(data.length() <= 1000);
      SharedPreferences.Editor e = p.edit();
      if (prefs) {
        for (int k = 0; k < defaults.length; k++) {
          String f = defaults[k];
          if (meta.has(f)) {
            int v = meta.getInt(f);
            check(v >= 0 && v < bounds[k]);
            e.putInt(f, v);
          }
        }
        for (String f : switches)
          if (meta.has(f) && !f.equals("confirm")) e.putBoolean(f, meta.getBoolean(f));
      }
      for (int i = 0; i < data.length(); i++) {
        Job.status = "Restoring " + (i + 1) + " / " + data.length();
        JSONObject room = data.getJSONObject(i);
        String id = UUID.randomUUID().toString();
        rooms.put(id);
        String name = room.getString("name").trim();
        check(!name.isEmpty() && name.length() < 512);
        e.putString("name" + id, name + " (restored)");
        for (int k = 0; k < fields.length; k++) {
          String f = fields[k];
          if (room.has(f)) {
            int v = room.getInt(f);
            check(v >= 0 && v < limits[k]);
            e.putInt(f + id, v);
          }
        }
        JSONArray items = room.getJSONArray("items");
        check(items.length() <= 10000);
        Map<String, String> ids = new HashMap<>();
        StringBuilder signature = new StringBuilder();
        for (int j = 0; j < items.length(); j++) {
          JSONObject x = items.getJSONObject(j);
          String type = x.getString("type");
          if (type.equals("text")) {
            check(room.optInt("kind") != 0 && !x.has("id") && !x.has("out"));
            continue;
          }
          check(room.optInt("kind") != 1 && type.matches("image|video|audio|file"));
          String old = x.getString("id");
          check(old.matches("[a-f0-9-]{36}[.][a-z0-9]{2,6}") && !ids.containsKey(old));
          check(z.getNextEntry().getName().equals("files/" + old));
          String fresh = UUID.randomUUID() + old.substring(36);
          File f = new File(c.getFilesDir(), fresh);
          check(f.createNewFile());
          created.add(f);
          long size = x.getLong("bytes");
          check(size >= 0 && size < f.getUsableSpace() - 268435456);
          try (OutputStream out = new FileOutputStream(f)) {
            copy(z, out, size);
          }
          check(f.length() == size);
          if (!type.equals("file"))
            check(type.equals(Engine.inspect(f, x.optString("name")).getString("type")));
          ids.put(old, fresh);
          x.put("id", fresh);
          if (!x.has("out")) signature.append(fresh);
        }
        if (room.has("draft")) {
          JSONObject draft = room.getJSONObject("draft");
          boolean valid = true;
          for (String track : new String[] {"images", "audio"}) {
            JSONArray clips = draft.getJSONArray(track);
            for (int j = 0; j < clips.length(); j++) {
              JSONObject clip = clips.getJSONObject(j);
              String fresh = ids.get(clip.getString("id"));
              if (fresh == null) valid = false;
              else clip.put("id", fresh);
            }
          }
          if (valid)
            e.putString("draft" + id, draft.put("signature", signature.toString()).toString());
        }
        e.putString(id, items.toString());
      }
      check(
          z.getNextEntry().getName().equals("complete")
              && z.read() == -1
              && z.getNextEntry() == null);
      e.putString("rooms", rooms.toString());
      if (p.getString("current", "").isEmpty() && rooms.length() > 0)
        e.putString("current", rooms.getString(0));
      ok = e.commit();
      check(ok);
    } finally {
      if (!ok) for (File f : created) f.delete();
    }
  }
}
