package com.kankan.iptv.ui;

import android.app.Activity;
import android.graphics.Bitmap;
import android.provider.Settings;
import android.os.Looper;
import android.view.View;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {21, 33})
public class WaitingBackdropViewTest {
    private WaitingBackdropView attach(ActivityController<Activity> controller, List<Runnable> work) {
        Activity activity = controller.create().start().resume().get();
        WaitingBackdropView backdrop = new WaitingBackdropView(activity, null, work::add);
        activity.setContentView(backdrop);
        controller.visible();
        windowVisibility(backdrop, View.VISIBLE);
        backdrop.layout(0, 0, 64, 36);
        return backdrop;
    }

    private void draw(WaitingBackdropView backdrop) {
        backdrop.draw(new android.graphics.Canvas(
                Bitmap.createBitmap(64, 36, Bitmap.Config.ARGB_8888)));
    }

    @Test public void waterPreparationDoesNotBlockTheFirstDrawOrReviveADetachedView() {
        List<Runnable> work = new ArrayList<>();
        try (ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class)) {
            WaitingBackdropView backdrop = attach(controller, work);
            backdrop.setImageBitmap(Bitmap.createBitmap(64, 36, Bitmap.Config.ARGB_8888));
            draw(backdrop);
            assertEquals(1, work.size());
            assertNull(ReflectionHelpers.getField(backdrop, "surf"));
            controller.get().setContentView(new View(controller.get()));
            work.get(0).run();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertNull(ReflectionHelpers.getField(backdrop, "surf"));
            assertFalse(backdrop.isMotionRunning());
        }
    }

    @Test public void replacingThePhotoDiscardsThePreviousPreparationResult() {
        List<Runnable> work = new ArrayList<>();
        try (ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class)) {
            WaitingBackdropView backdrop = attach(controller, work);
            backdrop.setImageBitmap(Bitmap.createBitmap(64, 36, Bitmap.Config.ARGB_8888));
            draw(backdrop);
            Bitmap current = Bitmap.createBitmap(64, 36, Bitmap.Config.ARGB_8888);
            backdrop.setImageBitmap(current);
            draw(backdrop);
            assertEquals(2, work.size());
            work.get(0).run();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertNull(ReflectionHelpers.getField(backdrop, "surf"));
            work.get(1).run();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            CoastalSurf surf = ReflectionHelpers.getField(backdrop, "surf");
            assertTrue(surf.uses(current));
            draw(backdrop);
            assertEquals(2, work.size());
        }
    }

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
