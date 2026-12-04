package uk.samfox.cbeebiesplayer;

import android.content.Context;
import android.os.Environment;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

/** Finds shows on the SD card. Folders like "Numberblocks_Series_1..7" are merged into one show. */
public class Library {

    public static final String LIBRARY_FOLDER = "iplayer-downloads";

    public static class Show {
        public final String key;
        public final String name;
        public final List<File> folders = new ArrayList<File>();
        public final ArrayList<String> episodes = new ArrayList<String>();

        Show(String key, String name) {
            this.key = key;
            this.name = name;
        }
    }

    private static final String[] VIDEO_EXT = {
            ".mp4", ".m4v", ".mkv", ".ts", ".avi", ".webm", ".3gp", ".mov", ".mpg", ".mpeg", ".flv", ".wmv"
    };

    private static final Set<String> SKIP_DIRS = new HashSet<String>(Arrays.asList(
            "android", "lost.dir", "dcim", ".thumbnails", "music", "podcasts", "ringtones",
            "alarms", "notifications", "pictures", "download", "downloads", "documents"));

    // Strips "Series 1", "Season 2", "S3", "Series_1_-_Something" etc. from the end of a folder name
    private static final Pattern SERIES = Pattern.compile(
            "(?i)[\\s\\-:,]*\\b(series|season|seasons|ser|s)\\s*\\d+\\b.*$");

    public static String cleanName(String raw) {
        String n = raw.replace('_', ' ').replace('.', ' ').replaceAll("\\s+", " ").trim();
        n = SERIES.matcher(n).replaceFirst("").trim();
        n = n.replaceAll("[\\s\\-:,]+$", "").trim();
        return n;
    }

    public static String keyFor(String name) {
        return name.toLowerCase(Locale.UK).replaceAll("[^a-z0-9]", "");
    }

    private static String canon(File f) {
        try {
            return f.getCanonicalPath();
        } catch (Exception e) {
            return f.getAbsolutePath();
        }
    }

    /** Every storage volume we can see (SD card first). */
    static List<File> volumes(Context c) {
        Map<String, File> vols = new LinkedHashMap<String, File>();
        try {
            File[] ext = c.getExternalFilesDirs(null);
            if (ext != null) {
                for (File f : ext) {
                    if (f == null) continue;
                    String p = f.getAbsolutePath();
                    int i = p.indexOf("/Android/");
                    if (i > 0) {
                        File v = new File(p.substring(0, i));
                        vols.put(canon(v), v);
                    }
                }
            }
        } catch (Exception ignored) { }
        File[] l = new File("/storage").listFiles();
        if (l != null) {
            for (File f : l) {
                String n = f.getName();
                if (n.equals("self") || n.equals("emulated") || !f.isDirectory()) continue;
                vols.put(canon(f), f);
            }
        }
        File primary = Environment.getExternalStorageDirectory();
        vols.put(canon(primary), primary);
        // SD card volumes before internal storage
        List<File> sd = new ArrayList<File>();
        List<File> internal = new ArrayList<File>();
        for (File v : vols.values()) {
            if (v.getAbsolutePath().contains("emulated") || v.getAbsolutePath().equals("/sdcard")) internal.add(v);
            else sd.add(v);
        }
        sd.addAll(internal);
        return sd;
    }

    private static File findNamed(File dir, String name, int depth) {
        File[] kids = dir.listFiles();
        if (kids == null) return null;
        for (File k : kids) {
            if (k.isDirectory() && k.getName().equalsIgnoreCase(name)) return k;
        }
        if (depth <= 0) return null;
        for (File k : kids) {
            if (!k.isDirectory() || k.isHidden() || SKIP_DIRS.contains(k.getName().toLowerCase(Locale.UK))) continue;
            File f = findNamed(k, name, depth - 1);
            if (f != null) return f;
        }
        return null;
    }

    /** Folders whose sub-folders are shows. Prefers "iplayer-downloads"; otherwise the SD card root. */
    public static List<File> libraryRoots(Context c) {
        List<File> vols = volumes(c);
        Map<String, File> libs = new LinkedHashMap<String, File>();
        for (File v : vols) {
            File d = findNamed(v, LIBRARY_FOLDER, 2);
            if (d != null) libs.put(canon(d), d);
        }
        if (libs.isEmpty()) {
            for (File v : vols) {
                if (v.getAbsolutePath().contains("emulated")) continue;
                libs.put(canon(v), v);
            }
        }
        return new ArrayList<File>(libs.values());
    }

    static boolean isVideo(String name) {
        String n = name.toLowerCase(Locale.UK);
        if (n.startsWith(".")) return false;
        for (String e : VIDEO_EXT) if (n.endsWith(e)) return true;
        return false;
    }

    private static void collect(File dir, List<String> out, Set<String> seen, int depth) {
        if (depth > 6) return;
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File k : kids) {
            if (k.isHidden()) continue;
            if (k.isDirectory()) {
                collect(k, out, seen, depth + 1);
            } else if (isVideo(k.getName()) && k.length() > 0) {
                String p = canon(k);
                if (seen.add(p)) out.add(k.getAbsolutePath());
            }
        }
    }

    public static List<Show> scan(Context c) {
        Map<String, Show> map = new TreeMap<String, Show>();
        Set<String> seen = new HashSet<String>();
        for (File lib : libraryRoots(c)) {
            File[] kids = lib.listFiles();
            if (kids == null) continue;
            for (File d : kids) {
                if (!d.isDirectory() || d.isHidden()) continue;
                if (SKIP_DIRS.contains(d.getName().toLowerCase(Locale.UK))) continue;
                String name = cleanName(d.getName());
                if (name.isEmpty()) name = d.getName();
                String key = keyFor(name);
                if (key.isEmpty()) continue;
                Show s = map.get(key);
                if (s == null) {
                    s = new Show(key, name);
                    map.put(key, s);
                }
                s.folders.add(d);
                collect(d, s.episodes, seen, 0);
            }
        }
        List<Show> out = new ArrayList<Show>();
        for (Show s : map.values()) if (!s.episodes.isEmpty()) out.add(s);
        return out;
    }
}
