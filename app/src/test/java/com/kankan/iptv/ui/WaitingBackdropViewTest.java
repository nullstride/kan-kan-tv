package com.kankan.iptv.ui;

import android.app.Activity;
import android.graphics.Bitmap;
import android.provider.Settings;
import android.view.View;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {21, 33})
public class WaitingBackdropViewTest {
    private void windowVisibility(WaitingBackdropView backdrop, int visibility) {
        // Robolectric attaches the hierarchy without making its simulated window visible.
        Object info = ReflectionHelpers.getField(backdrop, "mAttachInfo");
        ReflectionHelpers.setField(info, "mWindowVisibility", visibility);
        backdrop.dispatchWindowVisibilityChanged(visibility);
    }

    @Test public void motionStopsWhenVideoReplacesTheBackdropAndWhenItDetaches() {
        WaitingBackdropView backdrop;
        try (ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class)) {
            Activity activity = controller.create().start().resume().get();
            backdrop = new WaitingBackdropView(activity, null);
            backdrop.setImageBitmap(Bitmap.createBitmap(64, 36, Bitmap.Config.ARGB_8888));
            activity.setContentView(backdrop);
            controller.visible();
            windowVisibility(backdrop, View.VISIBLE);
            assertTrue(backdrop.isMotionRunning());
            backdrop.layout(0, 0, 640, 360);
            backdrop.draw(new android.graphics.Canvas(
                    Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888)));
            backdrop.setVisibility(View.GONE);
            assertFalse(backdrop.isMotionRunning());
            backdrop.setVisibility(View.VISIBLE);
            assertTrue(backdrop.isMotionRunning());
            windowVisibility(backdrop, View.GONE);
            assertFalse(backdrop.isMotionRunning());
            windowVisibility(backdrop, View.VISIBLE);
            assertTrue(backdrop.isMotionRunning());
            Settings.Global.putFloat(activity.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 0);
            try {
                backdrop.onWindowFocusChanged(true);
                assertFalse(backdrop.isMotionRunning());
            } finally {
                Settings.Global.putFloat(activity.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1);
            }
            backdrop.onWindowFocusChanged(true);
            assertTrue(backdrop.isMotionRunning());
            activity.setContentView(new View(activity));
            assertFalse(backdrop.isMotionRunning());
        }
    }
}
