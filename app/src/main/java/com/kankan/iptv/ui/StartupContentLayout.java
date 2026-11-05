package com.kankan.iptv.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.util.AttributeSet;
import android.view.View;
import android.widget.FrameLayout;
import com.kankan.iptv.R;

/** Keep the playback surface active without recording UI hidden by the opening. */
public final class StartupContentLayout extends FrameLayout {
    private boolean covered;

    public StartupContentLayout(Context context, AttributeSet attributes) {
        super(context, attributes);
    }

    void setCovered(boolean covered) {
        this.covered = covered;
        invalidate();
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        if (!covered) {
            super.dispatchDraw(canvas);
            return;
        }
        View player = findViewById(R.id.ijk_video_view);
        if (player != null && player.getVisibility() == VISIBLE) {
            drawChild(canvas, player, getDrawingTime());
        }
    }
}
