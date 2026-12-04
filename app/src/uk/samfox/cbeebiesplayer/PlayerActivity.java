package uk.samfox.cbeebiesplayer;

import android.app.Activity;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.VideoView;

import java.util.ArrayList;
import java.util.Collections;

/** Full-screen, no controls. Plays the show's episodes in shuffled order, forever. Only a back button. */
public class PlayerActivity extends Activity implements
        MediaPlayer.OnPreparedListener, MediaPlayer.OnCompletionListener, MediaPlayer.OnErrorListener {

    public static final String EXTRA_EPISODES = "episodes";

    private final Handler ui = new Handler(Looper.getMainLooper());
    private VideoView video;
    private ArrayList<String> queue;
    private int index = 0;
    private int resumePos = 0;
    private int errorsInRow = 0;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);

        if (saved != null) {
            queue = saved.getStringArrayList("queue");
            index = saved.getInt("index", 0);
            resumePos = saved.getInt("pos", 0);
        }
        if (queue == null) {
            queue = getIntent().getStringArrayListExtra(EXTRA_EPISODES);
            if (queue == null || queue.isEmpty()) {
                finish();
                return;
            }
            queue = new ArrayList<String>(queue);
            Collections.shuffle(queue);
            index = 0;
        }

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);

        video = new VideoView(this);
        video.setOnPreparedListener(this);
        video.setOnCompletionListener(this);
        video.setOnErrorListener(this);
        root.addView(video, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER));

        Ui.BackButton back = new Ui.BackButton(this);
        int size = Ui.dp(this, 84);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(size, size, Gravity.TOP | Gravity.START);
        blp.setMargins(Ui.dp(this, 16), Ui.dp(this, 16), 0, 0);
        root.addView(back, blp);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });

        setContentView(root);
        Ui.immersive(getWindow());
        playCurrent();
    }

    private void playCurrent() {
        if (index < 0 || index >= queue.size()) index = 0;
        video.setVideoPath(queue.get(index));
        video.start();
    }

    private void next() {
        index++;
        if (index >= queue.size()) {
            String last = queue.get(queue.size() - 1);
            Collections.shuffle(queue);
            if (queue.size() > 1 && queue.get(0).equals(last)) Collections.swap(queue, 0, queue.size() - 1);
            index = 0;
        }
        resumePos = 0;
        playCurrent();
    }

    @Override
    public void onPrepared(MediaPlayer mp) {
        errorsInRow = 0;
        if (resumePos > 0) {
            video.seekTo(resumePos);
            resumePos = 0;
        }
        video.start();
    }

    @Override
    public void onCompletion(MediaPlayer mp) {
        next();
    }

    @Override
    public boolean onError(MediaPlayer mp, int what, int extra) {
        errorsInRow++;
        if (errorsInRow >= Math.min(queue.size(), 10)) {
            finish();
            return true;
        }
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!isFinishing()) next();
            }
        }, 300);
        return true; // no error dialog for the toddler
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (video != null) {
            int p = video.getCurrentPosition();
            if (p > 0) resumePos = p;
            video.pause();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        Ui.immersive(getWindow());
        if (video != null && !video.isPlaying()) video.start();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) Ui.immersive(getWindow());
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putStringArrayList("queue", queue);
        out.putInt("index", index);
        out.putInt("pos", video != null ? Math.max(video.getCurrentPosition(), resumePos) : resumePos);
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        if (video != null) video.stopPlayback();
        super.onDestroy();
    }
}
