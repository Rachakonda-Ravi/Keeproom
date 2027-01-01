package in.omkar.merge;

import android.content.*;
import android.util.Patterns;
import java.io.*;
import java.net.*;
import java.util.regex.*;
import javax.net.ssl.*;

class Links {
  static volatile HttpsURLConnection active;

  static void cancel() {
    HttpsURLConnection a = active;
    if (a != null) new Thread(a::disconnect).start();
  }

  static String find(String text) {
    Matcher m = Patterns.WEB_URL.matcher(text);
    if (!m.find()) return "";
    String link = m.group();
    return link.contains("://") ? link : "https://" + link;
  }

  static synchronized String title(String link, SharedPreferences p) {
    try {
      if (!p.getBoolean("network", false)) return "";
      URI u = new URI(link);
      String host = u.getHost();
      if (!"https".equalsIgnoreCase(u.getScheme())
          || host == null
          || u.getUserInfo() != null
          || u.getPort() != -1
          || !host.matches("(?i)[a-z0-9.-]+\\.[a-z]{2,}")) return "";
      for (InetAddress addr : InetAddress.getAllByName(host)) {
        byte[] b = addr.getAddress();
        int first = b[0] & 255;
        if (addr.isAnyLocalAddress()
            || addr.isLoopbackAddress()
            || addr.isLinkLocalAddress()
            || addr.isSiteLocalAddress()
            || addr.isMulticastAddress()
            || first == 0
            || first == 100
            || (b.length == 16 && (first & 254) == 252)) return "";
      }
      HttpsURLConnection a = (HttpsURLConnection) u.toURL().openConnection();
      active = a;
      a.setInstanceFollowRedirects(false);
      a.setUseCaches(false);
      a.setConnectTimeout(3500);
      a.setReadTimeout(3500);
      if (!p.getBoolean("network", false)
          || a.getResponseCode() != 200
          || !String.valueOf(a.getContentType()).startsWith("text/html")) return "";
      try (InputStream in = a.getInputStream()) {
        byte[] b = new byte[65536];
        int n = 0, r;
        while (n < b.length
            && p.getBoolean("network", false)
            && (r = in.read(b, n, b.length - n)) > 0) n += r;
        Matcher m =
            Pattern.compile("(?is)<title[^>]*>([^<]{1,500})</title>")
                .matcher(new String(b, 0, n, "UTF-8"));
        if (m.find()) return m.group(1).replace("&amp;", "&").replaceAll("\\s+", " ").trim();
      }
    } catch (Exception ignored) {
    } finally {
      if (active != null) active.disconnect();
      active = null;
    }
    return "";
  }
}
