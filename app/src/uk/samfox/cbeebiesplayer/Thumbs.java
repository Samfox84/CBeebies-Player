package uk.samfox.cbeebiesplayer;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Picture for each show button: a jpg/png in the folder if there is one, else a frame from an episode. Cached. */
public class Thumbs {

    static File dir(Context c) {
        File d = new File(c.getFilesDir(), "thumbs");
        d.mkdirs();
        return d;
    }

    public static void clear(Context c) {
        File[] l = dir(c).listFiles();
        if (l != null) for (File f : l) f.delete();
    }

    public static Bitmap load(Context c, Library.Show s) {
        File tf = new File(dir(c), s.key + ".jpg");
        if (tf.exists()) {
            Bitmap b = BitmapFactory.decodeFile(tf.getAbsolutePath());
            if (b != null) return b;
        }
        Bitmap b = null;
        for (File f : s.folders) {
            File img = findImage(f, 0);
            if (img != null) {
                b = decodeScaled(img, 480);
                if (b != null) break;
            }
        }
        if (b == null) {
            List<String> eps = new ArrayList<String>(s.episodes);
            Collections.shuffle(eps);
            for (int i = 0; i < Math.min(3, eps.size()) && b == null; i++) b = frame(eps.get(i));
        }
        if (b != null) {
            FileOutputStream o = null;
            try {
                o = new FileOutputStream(tf);
                b.compress(Bitmap.CompressFormat.JPEG, 85, o);
            } catch (Exception ignored) {
            } finally {
                try { if (o != null) o.close(); } catch (Exception ignored) { }
            }
        }
        return b;
    }

    private static boolean isImage(String n) {
        n = n.toLowerCase(Locale.UK);
        return !n.startsWith(".") && (n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png"));
    }

    private static File findImage(File dir, int depth) {
        File[] kids = dir.listFiles();
        if (kids == null) return null;
        File any = null;
        for (File k : kids) {
            if (k.isFile() && isImage(k.getName())) {
                String n = k.getName().toLowerCase(Locale.UK);
                if (n.startsWith("folder") || n.startsWith("poster") || n.startsWith("cover") || n.startsWith("show")) return k;
                if (any == null) any = k;
            }
        }
        if (any != null) return any;
        if (depth >= 2) return null;
        for (File k : kids) {
            if (k.isDirectory() && !k.isHidden()) {
                File f = findImage(k, depth + 1);
                if (f != null) return f;
            }
        }
        return null;
    }

    private static Bitmap decodeScaled(File f, int maxW) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            int s = 1;
            while (o.outWidth / (s * 2) >= maxW) s *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = s;
            return BitmapFactory.decodeFile(f.getAbsolutePath(), o2);
        } catch (Throwable t) {
            return null;
        }
    }

    private static Bitmap frame(String path) {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(path);
            long durMs = 0;
            try { durMs = Long.parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)); } catch (Exception ignored) { }
            long t = durMs > 0 ? Math.min(90000L, durMs / 3) : 30000L;
            Bitmap b = r.getFrameAtTime(t * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            if (b == null) return null;
            if (b.getWidth() > 480) {
                int h = Math.round(b.getHeight() * (480f / b.getWidth()));
                Bitmap sb = Bitmap.createScaledBitmap(b, 480, h, true);
                if (sb != b) b.recycle();
                b = sb;
            }
            return b;
        } catch (Throwable t) {
            return null;
        } finally {
            try { r.release(); } catch (Throwable ignored) { }
        }
    }
}
