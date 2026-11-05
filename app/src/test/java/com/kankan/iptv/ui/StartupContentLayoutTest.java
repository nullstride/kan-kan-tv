package com.kankan.iptv.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.widget.FrameLayout;
import androidx.test.core.app.ApplicationProvider;
import com.kankan.iptv.R;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.assertEquals;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {21, 33})
public class StartupContentLayoutTest {
    private static final class DrawingView extends View {
        int draws;
        DrawingView(Context context) { super(context); }
        @Override protected void onDraw(Canvas canvas) { draws++; }
    }

    @Test public void coveringThePageKeepsThePlayerDrawingAndDefersOnlyTheHiddenUi() {
        Context context = ApplicationProvider.getApplicationContext();
        StartupContentLayout page = new StartupContentLayout(context, null);
        DrawingView player = new DrawingView(context), panel = new DrawingView(context);
        player.setId(R.id.ijk_video_view);
        page.addView(player, new FrameLayout.LayoutParams(64, 36));
        page.addView(panel, new FrameLayout.LayoutParams(64, 36));
        page.measure(View.MeasureSpec.makeMeasureSpec(64, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(36, View.MeasureSpec.EXACTLY));
        page.layout(0, 0, 64, 36);
        Canvas canvas = new Canvas(Bitmap.createBitmap(64, 36, Bitmap.Config.ARGB_8888));
        page.setCovered(true);
        page.draw(canvas);
        assertEquals(1, player.draws);
        assertEquals(0, panel.draws);
        assertEquals(View.VISIBLE, player.getVisibility());
        assertEquals(View.VISIBLE, panel.getVisibility());
        page.setCovered(false);
        page.draw(canvas);
        assertEquals(2, player.draws);
        assertEquals(1, panel.draws);
    }
}
