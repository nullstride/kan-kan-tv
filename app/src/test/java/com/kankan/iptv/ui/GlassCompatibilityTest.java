package com.kankan.iptv.ui;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.SystemClock;
import android.widget.FrameLayout;
import android.widget.ImageView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(application = android.app.Application.class)
public class GlassCompatibilityTest {
    @Test @Config(sdk = {21, 28, 31})
    public void oldSystemsCanCreateClearAndReleaseMaterials() {
        try (Fixture fixture = new Fixture()) {
            assertNotNull(fixture.panel.getBackground());
            fixture.glass.clear();
        }
    }

    @Test @Config(sdk = {28, 31}) @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void sampledProgrammeColoursRemainVisibleAndCornersStayClipped() {
        try (Fixture fixture = new Fixture()) {
            Bitmap background = Bitmap.createBitmap(600, 180, Bitmap.Config.ARGB_8888);
            Canvas source = new Canvas(background);
            source.drawColor(Color.RED);
            android.graphics.Paint paint = new android.graphics.Paint();
            paint.setColor(Color.BLUE); source.drawRect(300, 0, 600, 180, paint);
            fixture.backdrop(background);
            Bitmap result = fixture.render();
            int red = result.getPixel(120, 90), blue = result.getPixel(480, 90);
            assertTrue("Red programme content must survive the material", Color.red(red) > 140);
            assertTrue(Color.red(red) > Color.blue(red) * 2);
            assertTrue("Blue programme content must survive the material", Color.blue(blue) > 140);
            assertTrue(Color.blue(blue) > Color.red(blue) * 2);
            assertEquals("No rectangular fill outside the rounded contour", 0, Color.alpha(result.getPixel(0, 0)));
        }
    }

    @Test @Config(sdk = 28) @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void compatibilityFramesCrossfadeInsteadOfJumping() {
        try (Fixture fixture = new Fixture()) {
            fixture.backdrop(solid(Color.RED));
            ReflectionHelpers.setField(fixture.glass, "previousBackdrop", solid(Color.BLUE));
            ReflectionHelpers.setField(fixture.glass, "framePublishedAt", SystemClock.uptimeMillis() - 40);
            int middle = fixture.render().getPixel(300, 90);
            assertTrue("Both frames contribute during the transition", Color.red(middle) > 50);
            assertTrue(Color.blue(middle) > 50);
            assertTrue(Math.abs(Color.red(middle) - Color.blue(middle)) < 10);
        }
    }

    @Test @Config(sdk = 28) @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void missingVideoCaptureKeepsTheMaterialTranslucent() {
        try (Fixture fixture = new Fixture()) {
            int alpha = Color.alpha(fixture.render().getPixel(300, 90));
            assertTrue("Capture failures must keep a readable material", alpha > 100);
            assertTrue("Capture failures must not produce an opaque card", alpha < 230);
        }
    }

    @Test @Config(sdk = 28) @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void staleOpticalFrameCannotSurviveAnInvalidatedVideoSource() {
        try (Fixture fixture = new Fixture()) {
            ReflectionHelpers.setField(fixture.glass, "compatibilityOptics", true);
            ReflectionHelpers.setField(fixture.panel.getBackground(), "opticalFrame", solid(Color.RED));
            android.graphics.Rect tile = ReflectionHelpers.getField(fixture.panel.getBackground(), "opticalTile");
            tile.set(0, 0, 600, 180);
            int pixel = fixture.render().getPixel(300, 90);
            assertTrue("A source transition must not retain the old optical image", Color.alpha(pixel) < 230);
        }
    }

    private static Bitmap solid(int color) {
        Bitmap bitmap = Bitmap.createBitmap(600, 180, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(color);
        return bitmap;
    }

    private static final class Fixture implements AutoCloseable {
        final ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class).setup().visible();
        final Activity activity = controller.get();
        final FrameLayout panel = new FrameLayout(activity);
        final VideoGlass glass;

        Fixture() {
            activity.getApplicationInfo().flags |= android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE;
            activity.getIntent().putExtra("glass_force_fallback", true);
            FrameLayout root = new FrameLayout(activity);
            FrameLayout video = new FrameLayout(activity);
            ImageView preview = new ImageView(activity);
            root.addView(video); root.addView(preview); root.addView(panel);
            activity.setContentView(root);
            root.layout(0, 0, 600, 180); panel.layout(0, 0, 600, 180);
            glass = new VideoGlass(video, preview, panel);
            int[] position = ReflectionHelpers.getField(glass, "videoPosition");
            panel.getLocationOnScreen(position);
            ReflectionHelpers.setField(glass, "videoWidth", 600);
            ReflectionHelpers.setField(glass, "videoHeight", 180);
        }

        void backdrop(Bitmap bitmap) { ReflectionHelpers.setField(glass, "backdrop", bitmap); }

        Bitmap render() {
            Bitmap bitmap = Bitmap.createBitmap(600, 180, Bitmap.Config.ARGB_8888);
            panel.getBackground().setBounds(0, 0, 600, 180);
            panel.getBackground().draw(new Canvas(bitmap));
            return bitmap;
        }

        @Override public void close() { glass.release(); controller.close(); }
    }
}
