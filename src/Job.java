package in.omkar.merge;

import android.app.*;
import android.content.*;
import android.database.*;
import android.net.*;
import android.os.*;
import java.io.*;
import java.util.*;
import org.json.*;

public class Job extends Service {
  static volatile boolean busy;
  static volatile String notice = "";
  boolean levels;

  void saved(File file) throws Exception {
    ContentValues v = new ContentValues();
    v.put("_display_name", "Keeproom-" + System.currentTimeMillis() + file.getName().substring(36));
    v.put("mime_type", getContentResolver().getType(Files.uri(file)));
    v.put("relative_path", "Download/Keeproom");
    v.put("is_pending", 1);
    Uri u =
        getContentResolver().insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
    if (u == null) throw new IOException();
    try {
      try (InputStream in = new FileInputStream(file);
          OutputStream out = getContentResolver().openOutputStream(u)) {
        Archive.copy(in, out, file.length());
      }
      v.clear();
      v.put("is_pending", 0);
      getContentResolver().update(u, v, null, null);
    } catch (Exception e) {
      getContentResolver().delete(u, null, null);
      throw e;
    }
  }

  static volatile String status = "", error = "", report = "";
  static volatile int rev;
  static ArrayList<Uri> imports;
  NotificationManager nm;
  Notification.Builder nb;
  long last;

  public IBinder onBind(Intent i) {
    return null;
  }

  void progress(String s) {
    status = s;
    if (System.currentTimeMillis() - last > 900) {
      last = System.currentTimeMillis();
      nm.notify(1, nb.setContentText(s).build());
    }
  }

  public int onStartCommand(Intent intent, int flags, int id) {
    nm = getSystemService(NotificationManager.class);
    nm.createNotificationChannel(new NotificationChannel("work", "Merge progress", 2));
    nb =
        new Notification.Builder(this, "work")
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("Keeproom")
            .setContentIntent(
                PendingIntent.getActivity(
                    this, 0, new Intent(this, Main.class), PendingIntent.FLAG_IMMUTABLE))
            .setOngoing(true);
    startForeground(
        1,
        nb.build(),
        Build.VERSION.SDK_INT >= 35
            ? android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
            : android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
    String key = intent.getStringExtra("key"), mode = intent.getAction();
    new Thread(
            () -> {
              PowerManager.WakeLock lock =
                  getSystemService(PowerManager.class).newWakeLock(1, "Keeproom:render");
              lock.acquire(7200000);
              ArrayList<File> made = new ArrayList<>();
              try {
                SharedPreferences p = getSharedPreferences("room", 0);
                JSONArray list = new JSONArray(p.getString(key, "[]"));
                levels = p.getBoolean("normalize", false);
                if (mode.equals("backup")) {
                  Archive.write(this, p, intent.getData(), p.getBoolean("backupReplies", true));
                  notice = "ZIP written to selected provider";
                  return;
                }
                if (mode.equals("restore")) {
                  Archive.restore(this, p, intent.getData(), p.getBoolean("restorePrefs", false));
                  notice = "Library restored as separate copies";
                  return;
                }
                if (mode.equals("add")) {
                  int n = 0;
                  for (Uri u : imports) {
                    progress("Adding " + (++n) + " of " + imports.size());
                    if (u == null
                        || !"content".equals(u.getScheme())
                        || "in.omkar.merge.files".equals(u.getAuthority()))
                      throw new IOException("Choose media from another app.");
                    String name = "Media " + n;
                    try (Cursor c =
                        getContentResolver()
                            .query(u, new String[] {"_display_name"}, null, null, null)) {
                      if (c != null && c.moveToFirst() && c.getString(0) != null)
                        name = c.getString(0);
                    }
                    File tmp = File.createTempFile("item", "tmp", getCacheDir());
                    try {
                      try (InputStream in = getContentResolver().openInputStream(u);
                          OutputStream os = new FileOutputStream(tmp)) {
                        byte[] b = new byte[131072];
                        int r;
                        long size = 0, max = tmp.getUsableSpace() - 268435456;
                        while ((r = in.read(b)) != -1) {
                          size += r;
                          Engine.require(size < max, "Free more storage first");
                          os.write(b, 0, r);
                        }
                      }
                      JSONObject x;
                      try {
                        x = Engine.inspect(tmp, name.substring(0, Math.min(150, name.length())));
                      } catch (Exception ex) {
                        if (p.getInt("kind" + key, 0) != 2) throw ex;
                        String suffix =
                            name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
                        if (!suffix.matches("[a-z0-9]{2,6}")) suffix = "bin";
                        x =
                            new JSONObject()
                                .put("id", UUID.randomUUID() + "." + suffix)
                                .put("name", name)
                                .put("type", "file");
                      }
                      File f = new File(getFilesDir(), x.getString("id"));
                      Engine.require(tmp.renameTo(f), "Could not store file");
                      made.add(f);
                      list.put(x);
                    } finally {
                      tmp.delete();
                    }
                  }
                } else if (mode.equals("manual")) {
                  JSONObject plan = new JSONObject(p.getString("plan" + key, "{}"));
                  Manual editor = new Manual(this, plan, p.getInt("effect" + key, 0));
                  editor.config(p, key);
                  JSONObject result = editor.export();
                  made.add(new File(getFilesDir(), result.getString("id")));
                  list.put(result);
                } else {
                  Engine engine = new Engine(this, list);
                  engine.config(p, key);
                  engine.effect = p.getInt("effect" + key, 0);
                  engine.check(!mode.equals("quick"));
                  if (mode.equals("check")) {
                    report =
                        engine.lengths.size()
                            + (engine.pics.isEmpty() ? " clips" : " pairs")
                            + "   ·   "
                            + Engine.time(engine.total)
                            + "\n\n"
                            + (engine.warning.isEmpty()
                                ? "Order, durations and file checks passed."
                                : engine.warning)
                            + "\n\n"
                            + (engine.pics.isEmpty()
                                ? ""
                                : Main.effects[engine.effect]
                                    + "  ·  "
                                    + engine.normalizeCount
                                    + " audio conversions\n")
                            + "Speech and image text are not compared.";
                    return;
                  }
                  JSONObject result = engine.run(mode.equals("smart"));
                  made.add(new File(getFilesDir(), result.getString("id")));
                  list.put(result);
                }
                Engine.require(
                    p.edit().putString(key, list.toString()).commit(), "Unable to save project");
                made.clear();
                if (!mode.equals("add")) {
                  notice = "Export complete";
                  if (p.getBoolean("autosave", false))
                    try {
                      saved(
                          new File(
                              getFilesDir(),
                              list.getJSONObject(list.length() - 1).getString("id")));
                      notice = "Saved in Downloads / Keeproom";
                    } catch (Exception ignored) {
                      notice = "Export complete. Could not save a copy in Downloads.";
                    }
                  if (p.getBoolean("notify", true) && nm.areNotificationsEnabled())
                    nm.notify(
                        2, nb.setContentText(notice).setOngoing(false).setAutoCancel(true).build());
                }
              } catch (Exception e) {
                android.util.Log.e("Keeproom", "Processing failed", e);
                error =
                    mode.equals("backup")
                        ? "Backup failed. Check free space and the destination."
                        : mode.equals("restore")
                            ? "Restore failed. Check the ZIP and available space."
                            : e instanceof IOException && e.getMessage() != null
                                ? e.getMessage()
                                : "Cannot process this format. Try matching AAC or H.264 files.";
              } finally {
                for (File f : made) f.delete();
                imports = null;
                if (lock.isHeld()) lock.release();
                stopForeground(true);
                stopSelf(id);
                status = "";
                busy = false;
                rev++;
              }
            })
        .start();
    return START_NOT_STICKY;
  }
}
