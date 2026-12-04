package uk.samfox.cbeebiesplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Over-the-air updates from GitHub (Samfox84/CBeebies-Player, branch main, folder update/).
 * version.json is read through the GitHub API (no CDN caching), the APK from raw.githubusercontent.com.
 * Installs silently with root; falls back to the normal Android installer.
 */
public class Updater {

    static final String REPO = "Samfox84/CBeebies-Player";
    static final String VERSION_URL =
            "https://api.github.com/repos/" + REPO + "/contents/update/version.json?ref=main";
    static final String RAW_BASE = "https://raw.githubusercontent.com/" + REPO + "/main/update/";

    private static final int THEME = android.R.style.Theme_Material_Light_Dialog_Alert;

    static int localCode(Activity a) {
        try {
            return a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    static String localName(Activity a) {
        try {
            return a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    private static HttpURLConnection open(String url, boolean json) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", "CBeebies-Player");
        if (json) c.setRequestProperty("Accept", "application/vnd.github.raw");
        int code = c.getResponseCode();
        if (code != 200) throw new Exception("HTTP " + code);
        return c;
    }

    private static String get(String url) throws Exception {
        HttpURLConnection c = open(url, true);
        BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = r.readLine()) != null) sb.append(line).append('\n');
        r.close();
        c.disconnect();
        return sb.toString();
    }

    private static void message(Activity a, String title, String msg) {
        if (a.isFinishing()) return;
        new AlertDialog.Builder(a, THEME).setTitle(title).setMessage(msg).setPositiveButton("OK", null).show();
    }

    public static void check(final Activity a) {
        final ProgressDialog pd = new ProgressDialog(a, THEME);
        pd.setMessage("Checking for updates…");
        pd.setCancelable(false);
        pd.show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    JSONObject j = new JSONObject(get(VERSION_URL));
                    final int remote = j.getInt("versionCode");
                    final String rName = j.optString("versionName", String.valueOf(remote));
                    final String notes = j.optString("notes", "");
                    String apk = j.optString("apk", "");
                    final String apkUrl = apk.startsWith("http") ? apk : RAW_BASE + apk;
                    a.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            pd.dismiss();
                            if (remote <= localCode(a)) {
                                message(a, "Up to date", "You have the latest version (" + localName(a) + ").");
                                return;
                            }
                            new AlertDialog.Builder(a, THEME)
                                    .setTitle("Update available: v" + rName)
                                    .setMessage("Installed: v" + localName(a) + (notes.isEmpty() ? "" : "\n\n" + notes))
                                    .setPositiveButton("Install", new DialogInterface.OnClickListener() {
                                        @Override
                                        public void onClick(DialogInterface d, int w) {
                                            download(a, apkUrl);
                                        }
                                    })
                                    .setNegativeButton("Not now", null)
                                    .show();
                        }
                    });
                } catch (final Exception e) {
                    a.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            pd.dismiss();
                            message(a, "Couldn't check for updates", "Is the tablet on Wi-Fi?\n\n" + e.getMessage());
                        }
                    });
                }
            }
        }).start();
    }

    private static void download(final Activity a, final String url) {
        final ProgressDialog pd = new ProgressDialog(a, THEME);
        pd.setMessage("Downloading update…");
        pd.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        pd.setMax(100);
        pd.setCancelable(false);
        pd.show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                File dir = a.getExternalCacheDir() != null ? a.getExternalCacheDir() : a.getCacheDir();
                final File out = new File(dir, "update.apk");
                try {
                    HttpURLConnection c = open(url, false);
                    int total = c.getContentLength();
                    InputStream in = c.getInputStream();
                    FileOutputStream fo = new FileOutputStream(out);
                    byte[] buf = new byte[32768];
                    long done = 0;
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        fo.write(buf, 0, n);
                        done += n;
                        if (total > 0) {
                            final int pct = (int) (done * 100 / total);
                            a.runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    pd.setProgress(pct);
                                }
                            });
                        }
                    }
                    fo.close();
                    in.close();
                    c.disconnect();
                    if (out.length() < 10000) throw new Exception("Download looks incomplete");
                    out.setReadable(true, false);
                    final boolean rooted = installWithRoot(a, out);
                    a.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            pd.dismiss();
                            if (rooted) {
                                message(a, "Installing…", "The app will close and reopen by itself in a few seconds.");
                            } else {
                                installWithPrompt(a, out);
                            }
                        }
                    });
                } catch (final Exception e) {
                    a.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            pd.dismiss();
                            message(a, "Update failed", String.valueOf(e.getMessage()));
                        }
                    });
                }
            }
        }).start();
    }

    /** Silent install via su. Runs detached so it survives this app being killed during the install. */
    private static boolean installWithRoot(Activity a, File apk) {
        try {
            String tmp = "/data/local/tmp/cbp_update.apk";
            String pkg = a.getPackageName();
            String inner = "pm install -r " + tmp + " >/data/local/tmp/cbp_update.log 2>&1; rm -f " + tmp
                    + "; am start -n " + pkg + "/.HomeActivity >/dev/null 2>&1";
            String cmd = "cp '" + apk.getAbsolutePath() + "' " + tmp + " && chmod 644 " + tmp
                    + " && (nohup sh -c '" + inner + "' >/dev/null 2>&1 &) && echo CBP_OK";
            Process p = Runtime.getRuntime().exec(new String[]{"su", "-c", cmd});
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
            int rc = p.waitFor();
            return rc == 0 && sb.toString().contains("CBP_OK");
        } catch (Exception e) {
            return false;
        }
    }

    private static void installWithPrompt(Activity a, File apk) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(Uri.fromFile(apk), "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            a.startActivity(i);
        } catch (Exception e) {
            message(a, "Update failed", "Couldn't open the installer: " + e.getMessage());
        }
    }
}
