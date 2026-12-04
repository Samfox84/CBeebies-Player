package uk.samfox.cbeebiesplayer;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import android.view.Window;

final class Ui {
    private Ui() { }

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static void immersive(Window w) {
        w.getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    /** Big round back-arrow button for little fingers. */
    static class BackButton extends View {
        private final Paint circle = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arrow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        BackButton(Context c) {
            super(c);
            circle.setColor(0xCCFFFFFF);
            arrow.setColor(0xFF1A237E);
            arrow.setStyle(Paint.Style.STROKE);
            arrow.setStrokeCap(Paint.Cap.ROUND);
            arrow.setStrokeJoin(Paint.Join.ROUND);
            setContentDescription("Back");
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float r = Math.min(w, h) / 2f;
            canvas.drawCircle(w / 2f, h / 2f, r, circle);
            arrow.setStrokeWidth(r * 0.22f);
            float cx = w / 2f, cy = h / 2f, s = r * 0.45f;
            path.reset();
            path.moveTo(cx + s * 0.2f, cy - s);
            path.lineTo(cx - s * 0.8f, cy);
            path.lineTo(cx + s * 0.2f, cy + s);
            path.moveTo(cx - s * 0.8f, cy);
            path.lineTo(cx + s, cy);
            canvas.drawPath(path, arrow);
        }
    }
}
