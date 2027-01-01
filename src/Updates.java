package in.omkar.merge;

import android.content.*;
import android.net.Uri;
import android.widget.TextView;
import java.io.*;
import java.net.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

final class Updates {
  static final String REPO = "https://github.com/Rachakonda-Ravi/Keeproom";
  static final String API = "https://api.github.com/repos/Rachakonda-Ravi/Keeproom/releases/latest";
  static final long DAY = 86400000L;
  static final long INTERVAL = 90 * DAY;
  static final String TAG = "v[0-9]{1,6}\\.[0-9]{1,6}(?:\\.[0-9]{1,6})?";
  final Main m;
  final SharedPreferences p;
  final String installed;
  volatile HttpsURLConnection active;
  volatile int generation;
  boolean busy;
  String waiting;
  final Runnable schedule = this::onOpen;

  Updates(Main m) {
    this.m = m;
    p = m.p;
    String v;
    try {
      v = m.getPackageManager().getPackageInfo(m.getPackageName(), 0).versionName;
    } catch (Exception e) {
      v = "unknown";
    }
    installed = v;
  }

  boolean enabled() {
    return p.getBoolean("network", false);
  }

  static boolean newer(String tag, String local) {
    if (!tag.matches(TAG) || !("v" + local).matches(TAG)) return false;
    String[] a = tag.substring(1).split("[.]"), b = local.split("[.]");
    for (int i = 0; i < 3; i++) {
      int x = i < a.length ? Integer.parseInt(a[i]) : 0,
          y = i < b.length ? Integer.parseInt(b[i]) : 0;
      if (x != y) return x > y;
    }
    return false;
  }

  static String release(JSONObject data) throws Exception {
    String tag = data.getString("tag_name");
    if (!tag.matches(TAG) || data.getBoolean("draft") || data.getBoolean("prerelease"))
      throw new IOException();
    JSONArray assets = data.getJSONArray("assets");
    for (int i = 0; i < assets.length(); i++) {
      JSONObject a = assets.getJSONObject(i);
      if (a.optString("state").equals("uploaded")
          && a.optString("name").equals("Keeproom-" + tag.substring(1) + ".apk")
          && a.optLong("size") > 0) return tag;
    }
    throw new IOException();
  }

  void cancel() {
    generation++;
    waiting = null;
    busy = false;
    HttpsURLConnection c = active;
    if (c != null) new Thread(c::disconnect).start();
  }

  void network(boolean on) {
    cancel();
    Links.cancel();
    p.edit().putLong("offlineSince", System.currentTimeMillis()).apply();
    if (on && p.getBoolean("updateChecks", true)) check(false);
  }

  boolean allowed(int ticket) {
    return generation == ticket && enabled();
  }

  String fetch(int ticket) throws Exception {
    if (!allowed(ticket)) throw new IOException();
    HttpsURLConnection c = (HttpsURLConnection) new URL(API).openConnection();
    active = c;
    try {
      c.setUseCaches(false);
      c.setInstanceFollowRedirects(false);
      c.setConnectTimeout(7000);
      c.setReadTimeout(7000);
      c.setRequestProperty("User-Agent", "Keeproom-Android");
      c.setRequestProperty("Accept", "application/vnd.github+json");
      if (!allowed(ticket) || c.getResponseCode() != 200) throw new IOException();
      try (InputStream in = c.getInputStream();
          ByteArrayOutputStream buf = new ByteArrayOutputStream()) {
        byte[] b = new byte[8192];
        int n;
        while (allowed(ticket) && (n = in.read(b)) != -1) {
          if (buf.size() + n > 1048576) throw new IOException();
          buf.write(b, 0, n);
        }
        if (!allowed(ticket)) throw new IOException();
        return release(new JSONObject(buf.toString("UTF-8")));
      }
    } finally {
      if (active == c) active = null;
      c.disconnect();
    }
  }

  boolean visible() {
    return !m.isFinishing() && !m.isDestroyed() && !m.locked && m.resumed;
  }

  boolean quiet() {
    return visible()
        && !Job.busy
        && m.studio == null
        && !m.collecting
        && m.dialogs.isEmpty()
        && m.hasWindowFocus();
  }

  void resume() {
    m.handler.removeCallbacks(schedule);
    m.handler.postDelayed(schedule, 1800);
  }

  void onOpen() {
    if (!visible()) return;
    m.handler.removeCallbacks(schedule);
    m.handler.postDelayed(schedule, quiet() ? 3600000L : 60000L);
    if (!quiet()) return;
    long now = System.currentTimeMillis();
    if (!enabled()) {
      long since = p.getLong("offlineSince", 0);
      if (since == 0 || since > now) p.edit().putLong("offlineSince", now).apply();
      else if (now - since >= INTERVAL && p.getBoolean("offlineReminder", true)) {
        p.edit().putLong("offlineSince", now).apply();
        Main.Sheet s = m.new Sheet("Check for updates?");
        note(
            s,
            "Keeproom has been offline for at least 90 days. To check GitHub, turn on Network"
                + " access in Privacy & network. You can turn it off again afterwards.");
        s.row("Stay offline", m.ink, () -> {});
        s.row("Stop reminders", m.sub, () -> p.edit().putBoolean("offlineReminder", false).apply());
        s.action("Review network settings", m::privacy);
        s.show();
      }
      return;
    }
    if (waiting != null) {
      offer(waiting);
      return;
    }
    long last = p.getLong("lastAttempt", 0);
    if (p.getBoolean("updateChecks", true) && (now - last >= DAY || last > now)) check(false);
  }

  void check(boolean manual) {
    if (!enabled()) {
      if (manual)
        m.confirm(
            "Network access is off",
            "You can enable Network access to check GitHub. Keeproom stays offline until you turn"
                + " it on.",
            "Review settings",
            () -> {
              if (m.settingsPanel != null && m.settingsPanel.sheet.dialog.isShowing())
                m.settingsPanel.open(4);
              else m.privacy();
            });
      return;
    }
    if (busy) {
      if (manual) m.toast("Already checking for updates");
      return;
    }
    busy = true;
    int ticket = generation;
    if (manual) m.toast("Checking GitHub…");
    p.edit().putLong("lastAttempt", System.currentTimeMillis()).apply();
    new Thread(
            () -> {
              String result = null;
              try {
                result = fetch(ticket);
              } catch (Exception ignored) {
              }
              String tag = result;
              m.runOnUiThread(() -> {
                if (!allowed(ticket) || m.isDestroyed()) return;
                busy = false;
                if (tag == null) {
                  if (manual && visible()) m.toast("Could not check GitHub. Try again later.");
                  return;
                }
                p.edit().putLong("lastCheck", System.currentTimeMillis()).apply();
                if (m.settingsPanel != null
                    && m.settingsPanel.sheet.dialog.isShowing()
                    && m.tab == 7) m.settingsPanel.open(7);
                if (newer(tag, installed)) {
                  if (manual
                      || !tag.equals(p.getString("deferredTag", ""))
                      || System.currentTimeMillis() - p.getLong("deferredAt", 0) > 7 * DAY) {
                    if ((manual && visible()) || quiet()) offer(tag);
                    else waiting = tag;
                  }
                } else if (manual && visible()) m.toast("Keeproom " + installed + " is up to date");
              });
            },
            "Keeproom-release-check")
        .start();
  }

  void note(Main.Sheet s, String text) {
    TextView t = m.label(text, 15, m.sub);
    t.setMaxLines(10);
    m.add(s.body, t, -1, -2, 0);
  }

  void offer(String tag) {
    waiting = null;
    if (!enabled() || !newer(tag, installed)) return;
    p.edit()
        .putString("deferredTag", tag)
        .putLong("deferredAt", System.currentTimeMillis())
        .apply();
    Main.Sheet s = m.new Sheet("Keeproom " + tag.substring(1) + " is available");
    note(
        s,
        "Installed version "
            + installed
            + ". Open the official GitHub release to review changes and download the signed APK."
            + " Install over Keeproom to keep your library.");
    s.row("Remind me later", m.sub, () -> {});
    s.action(
        "Open GitHub release",
        () -> {
          if (!enabled()) return;
          try {
            m.startActivity(
                new Intent(Intent.ACTION_VIEW, Uri.parse(REPO + "/releases/tag/" + tag)));
          } catch (Exception e) {
            m.toast("No browser available");
          }
        });
    s.show();
  }
}
