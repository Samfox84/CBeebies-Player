package uk.samfox.cbeebiesplayer;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Space;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The big-button show list. Hold the top-right corner for 3 seconds for the parent menu. */
public class HomeActivity extends Activity {

    private static final int[] COLOURS = {
            0xFFE53935, 0xFF1E88E5, 0xFF43A047, 0xFFFB8C00, 0xFF8E24AA, 0xFF00ACC1, 0xFFF9A825, 0xFFD81B60
    };
    private static final int DIALOG_THEME = android.R.style.Theme_Material_Light_Dialog_Alert;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService scanner = Executors.newSingleThreadExecutor();
    private final ExecutorService thumbLoader = Executors.newSingleThreadExecutor();
    private final Map<String, ImageView> images = new HashMap<String, ImageView>();
    private final Map<String, Bitmap> bitmaps = new HashMap<String, Bitmap>();

    private LinearLayout grid;
    private TextView emptyMsg;
    private List<Library.Show> shows = new ArrayList<Library.Show>();
    private String signature = null;
    private long lastTap = 0;

    private final Runnable openGate = new Runnable() {
        @Override
        public void run() {
            showGate();
        }
    };

    private final BroadcastReceiver mediaReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            ui.postDelayed(new Runnable() {
                @Override
                public void run() {
                    rescan(false);
                }
            }, 1500);
        }
    };

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);

        FrameLayout root = new FrameLayout(this);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF2A6FDB, 0xFF0B3D91});
        root.setBackground(bg);

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 12);
        grid.setPadding(pad, pad, pad, pad);
        scroll.addView(grid, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        emptyMsg = new TextView(this);
        emptyMsg.setTextColor(Color.WHITE);
        emptyMsg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        emptyMsg.setGravity(Gravity.CENTER);
        emptyMsg.setPadding(pad * 3, pad * 3, pad * 3, pad * 3);
        emptyMsg.setText("Looking for shows…");
        root.addView(emptyMsg, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // Invisible parent corner: hold for 3 seconds
        View corner = new View(this);
        int cs = Ui.dp(this, 90);
        root.addView(corner, new FrameLayout.LayoutParams(cs, cs, Gravity.TOP | Gravity.END));
        corner.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        ui.removeCallbacks(openGate);
                        ui.postDelayed(openGate, 3000);
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        ui.removeCallbacks(openGate);
                        break;
                }
                return true;
            }
        });

        setContentView(root);
        Ui.immersive(getWindow());

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_MEDIA_MOUNTED);
        f.addAction(Intent.ACTION_MEDIA_UNMOUNTED);
        f.addAction(Intent.ACTION_MEDIA_REMOVED);
        f.addAction(Intent.ACTION_MEDIA_EJECT);
        f.addDataScheme("file");
        registerReceiver(mediaReceiver, f);

        if (checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{
                    Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        rescan(true);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Ui.immersive(getWindow());
        rescan(false);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) Ui.immersive(getWindow());
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        buildGrid();
    }

    @Override
    public void onBackPressed() {
        // Toddler-proof: back does nothing on the show list
    }

    @Override
    protected void onDestroy() {
        try { unregisterReceiver(mediaReceiver); } catch (Exception ignored) { }
        ui.removeCallbacksAndMessages(null);
        scanner.shutdownNow();
        thumbLoader.shutdownNow();
        super.onDestroy();
    }

    // ---------- scanning ----------

    private void rescan(final boolean force) {
        scanner.execute(new Runnable() {
            @Override
            public void run() {
                final List<Library.Show> found = Library.scan(HomeActivity.this);
                StringBuilder sb = new StringBuilder();
                for (Library.Show s : found) sb.append(s.key).append(':').append(s.episodes.size()).append(';');
                final String sig = sb.toString();
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!force && sig.equals(signature)) return;
                        signature = sig;
                        shows = found;
                        if (force) bitmaps.clear();
                        buildGrid();
                    }
                });
            }
        });
    }

    // ---------- UI ----------

    private void buildGrid() {
        grid.removeAllViews();
        images.clear();
        if (shows.isEmpty()) {
            emptyMsg.setVisibility(View.VISIBLE);
            emptyMsg.setText(signature == null ? "Looking for shows…"
                    : "No shows found.\n\nPut show folders inside \"" + Library.LIBRARY_FOLDER + "\" on the SD card.");
            return;
        }
        emptyMsg.setVisibility(View.GONE);

        float density = getResources().getDisplayMetrics().density;
        int widthPx = getResources().getDisplayMetrics().widthPixels;
        int widthDp = (int) (widthPx / density);
        int cols = Math.max(2, widthDp / 300);
        int margin = Ui.dp(this, 10);
        int cardW = (widthPx - Ui.dp(this, 24) - cols * margin * 2) / cols;
        int cardH = (int) (cardW * 0.72f);

        LinearLayout row = null;
        for (int i = 0; i < shows.size(); i++) {
            if (i % cols == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                grid.addView(row, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, cardH, 1f);
            lp.setMargins(margin, margin, margin, margin);
            row.addView(makeCard(shows.get(i), i), lp);
        }
        int rem = shows.size() % cols;
        if (rem != 0 && row != null) {
            for (int k = rem; k < cols; k++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, cardH, 1f);
                lp.setMargins(margin, margin, margin, margin);
                row.addView(new Space(this), lp);
            }
        }
        loadThumbs();
    }

    private View makeCard(final Library.Show show, int i) {
        FrameLayout card = new FrameLayout(this);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(COLOURS[i % COLOURS.length]);
        shape.setCornerRadius(Ui.dp(this, 28));
        shape.setStroke(Ui.dp(this, 5), Color.WHITE);
        card.setBackground(shape);
        card.setClipToOutline(true);
        card.setElevation(Ui.dp(this, 6));

        ImageView img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        int inset = Ui.dp(this, 5);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
        ilp.setMargins(inset, inset, inset, inset);
        card.addView(img, ilp);
        images.put(show.key, img);
        Bitmap cached = bitmaps.get(show.key);
        if (cached != null) img.setImageBitmap(cached);

        TextView label = new TextView(this);
        label.setText(show.name);
        label.setTextColor(Color.WHITE);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        label.setGravity(Gravity.CENTER);
        label.setMaxLines(2);
        label.setShadowLayer(6, 0, 2, 0xFF000000);
        int p = Ui.dp(this, 8);
        label.setPadding(p, p, p, p);
        label.setBackgroundColor(0x99000000);
        FrameLayout.LayoutParams llp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        llp.setMargins(inset, 0, inset, inset);
        card.addView(label, llp);

        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(final View v) {
                long now = System.currentTimeMillis();
                if (now - lastTap < 1200) return; // ignore toddler double-taps
                lastTap = now;
                v.animate().scaleX(0.93f).scaleY(0.93f).setDuration(90).withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        v.animate().scaleX(1f).scaleY(1f).setDuration(90).start();
                        play(show);
                    }
                }).start();
            }
        });
        return card;
    }

    private void loadThumbs() {
        for (final Library.Show s : new ArrayList<Library.Show>(shows)) {
            if (bitmaps.containsKey(s.key)) continue;
            thumbLoader.execute(new Runnable() {
                @Override
                public void run() {
                    final Bitmap b = Thumbs.load(HomeActivity.this, s);
                    if (b == null) return;
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            bitmaps.put(s.key, b);
                            ImageView iv = images.get(s.key);
                            if (iv != null) iv.setImageBitmap(b);
                        }
                    });
                }
            });
        }
    }

    private void play(Library.Show show) {
        Intent i = new Intent(this, PlayerActivity.class);
        i.putStringArrayListExtra(PlayerActivity.EXTRA_EPISODES, show.episodes);
        startActivity(i);
    }

    // ---------- parent menu ----------

    private void showGate() {
        Random r = new Random();
        final int a = 3 + r.nextInt(7), b = 3 + r.nextInt(7);
        final int answer = a + b;
        List<Integer> opts = new ArrayList<Integer>();
        opts.add(answer);
        while (opts.size() < 3) {
            int w = answer + r.nextInt(9) - 4;
            if (w > 0 && !opts.contains(w)) opts.add(w);
        }
        Collections.shuffle(opts);
        final int o0 = opts.get(0), o1 = opts.get(1), o2 = opts.get(2);
        new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle("Grown-ups only")
                .setMessage("What is " + a + " + " + b + "?")
                .setPositiveButton(String.valueOf(o0), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { if (o0 == answer) showParentMenu(); }
                })
                .setNeutralButton(String.valueOf(o1), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { if (o1 == answer) showParentMenu(); }
                })
                .setNegativeButton(String.valueOf(o2), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { if (o2 == answer) showParentMenu(); }
                })
                .show();
    }

    private final Runnable clearThumbs = new Runnable() {
        @Override
        public void run() {
            Thumbs.clear(HomeActivity.this);
        }
    };

    private void refreshAll() {
        scanner.execute(clearThumbs);
        rescan(true);
    }

    private void showParentMenu() {
        int eps = 0;
        for (Library.Show s : shows) eps += s.episodes.size();
        String title = "CBeebies Player v" + Updater.localName(this)
                + "\n" + shows.size() + " shows, " + eps + " episodes";
        String[] items = {
                "Check for updates",
                "Rescan SD card + refresh pictures",
                "Open Android settings",
                "Choose Home app (launcher)",
                "Close"
        };
        new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle(title)
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        switch (which) {
                            case 0:
                                Updater.check(HomeActivity.this);
                                break;
                            case 1:
                                refreshAll();
                                break;
                            case 2:
                                startActivity(new Intent(Settings.ACTION_SETTINGS)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                                break;
                            case 3:
                                try {
                                    startActivity(new Intent(Settings.ACTION_HOME_SETTINGS)
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                                } catch (Exception e) {
                                    startActivity(new Intent(Settings.ACTION_SETTINGS)
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                                }
                                break;
                            default:
                                break;
                        }
                    }
                })
                .show();
    }
}
