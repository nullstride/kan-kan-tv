package com.kankan.iptv.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.os.Build;
import android.provider.Settings;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * TV-only restrained Liquid Glass focus lift & reduced-motion guard.
 * - Never scales touch devices (Pad/Phone)
 * - Strictly disables scale lift (scale=1.0f) when system animations are disabled (R12 / ST-049)
 * - Cancels prior animations immediately on rapid D-pad key bursts
 */
final class SettingsFocusAnimator {
    static final float TV_ROW_SCALE = 1.022f;
    static final float TV_BUTTON_SCALE = 1.035f;
    static final long DURATION_MS = 170L;

    private SettingsFocusAnimator() { }

    static Interpolator fluidInterpolator() {
        return Build.VERSION.SDK_INT >= 21
                ? new PathInterpolator(0.22f, 1f, 0.36f, 1f)
                : new DecelerateInterpolator(1.8f);
    }

    static boolean animatorsEnabled(@NonNull Context context) {
        if (Build.VERSION.SDK_INT >= 26) {
            return ValueAnimator.areAnimatorsEnabled();
        }
        return Settings.Global.getFloat(context.getContentResolver(),
                Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f;
    }

    static void applyFocusLift(@NonNull View view, boolean focused, boolean isTv, float focusScale) {
        view.animate().cancel();
        if (!isTv) {
            view.setScaleX(1f);
            view.setScaleY(1f);
            if (Build.VERSION.SDK_INT >= 21) view.setTranslationZ(0f);
            return;
        }
        boolean animated = animatorsEnabled(view.getContext());
        float targetScale = (focused && animated) ? focusScale : 1f;
        float targetZ = focused ? AdaptiveViews.dp(view.getContext(), 8) : 0f;
        if (!animated) {
            view.setScaleX(1f);
            view.setScaleY(1f);
            if (Build.VERSION.SDK_INT >= 21) view.setTranslationZ(targetZ);
            return;
        }
        if (Build.VERSION.SDK_INT >= 21) {
            view.animate().scaleX(targetScale).scaleY(targetScale).translationZ(targetZ)
                    .setDuration(DURATION_MS).setInterpolator(fluidInterpolator()).start();
        } else {
            view.animate().scaleX(targetScale).scaleY(targetScale)
                    .setDuration(DURATION_MS).setInterpolator(fluidInterpolator()).start();
        }
    }

    static void toggleAdjacentHairlines(@Nullable View above, @Nullable View below, boolean focused) {
        float targetAlpha = focused ? 0f : 1f;
        if (above != null) above.setAlpha(targetAlpha);
        if (below != null) below.setAlpha(targetAlpha);
    }
}
