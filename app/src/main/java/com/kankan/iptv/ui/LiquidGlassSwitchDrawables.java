package com.kankan.iptv.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.widget.CheckBox;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.SwitchCompat;

/**
 * High-fidelity Liquid Glass luminous silver switch drawables (non-green).
 * Matches docs/settings-acceptance/baseline/settings-liquid-glass-20261214.html:
 * - OFF: recessed dark smoked cavity + muted frosted-silver thumb on left
 * - ON: luminous frosted-silver Liquid Glass track + top specular rim + vertical '|' ON tick + pure white thumb
 * - TV focused row: enhanced OFF cavity depth & brighter ON silver sheen for 3m living-room legibility
 */
final class LiquidGlassSwitchDrawables {
    private LiquidGlassSwitchDrawables() { }

    static void install(@NonNull SwitchCompat sw, boolean isTv) {
        Context context = sw.getContext();
        sw.setTrackTintList(null);
        sw.setThumbTintList(null);
        sw.setShowText(false);
        sw.setSplitTrack(false);
        sw.setSwitchMinWidth(AdaptiveViews.dp(context, isTv ? 58 : 50));
        sw.setTrackDrawable(new TrackDrawable(context, isTv));
        sw.setThumbDrawable(new ThumbDrawable(context, isTv));
    }

    static void setRowFocused(@Nullable SwitchCompat sw, boolean focused) {
        if (sw == null) return;
        Drawable track = sw.getTrackDrawable();
        if (track instanceof TrackDrawable) {
            ((TrackDrawable) track).setRowFocused(focused);
        }
    }

    static boolean isLiquidGlassTrack(@Nullable Drawable drawable) {
        return drawable instanceof TrackDrawable;
    }

    static void installOnCheckBox(@NonNull CheckBox cb, boolean isTv) {
        Context context = cb.getContext();
        cb.setButtonDrawable(null);
        Drawable toggle = new CheckBoxSwitchDrawable(context, isTv);
        toggle.setBounds(0, 0, toggle.getIntrinsicWidth(), toggle.getIntrinsicHeight());
        cb.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, toggle, null);
        cb.setCompoundDrawablePadding(AdaptiveViews.dp(context, 12));
    }

    private static final class CheckBoxSwitchDrawable extends Drawable {
        private final TrackDrawable track;
        private final ThumbDrawable thumb;
        private final float density;
        private boolean checked;

        CheckBoxSwitchDrawable(Context context, boolean isTv) {
            this.density = context.getResources().getDisplayMetrics().density;
            this.track = new TrackDrawable(context, isTv);
            this.thumb = new ThumbDrawable(context, isTv);
        }

        @Override public int getIntrinsicWidth() { return track.getIntrinsicWidth(); }
        @Override public int getIntrinsicHeight() { return track.getIntrinsicHeight(); }
        @Override public boolean isStateful() { return true; }

        @Override protected boolean onStateChange(int[] stateSet) {
            boolean nextChecked = false;
            for (int s : stateSet) {
                if (s == android.R.attr.state_checked) nextChecked = true;
            }
            boolean changed = (nextChecked != checked);
            checked = nextChecked;
            changed |= track.setState(stateSet);
            changed |= thumb.setState(stateSet);
            if (changed) invalidateSelf();
            return changed;
        }

        @Override public void draw(@NonNull Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            track.setBounds(b);
            track.draw(canvas);
            int thumbSize = thumb.getIntrinsicWidth();
            int inset = Math.round(density);
            int left = checked ? (b.right - thumbSize + inset) : (b.left - inset);
            int top = b.centerY() - thumbSize / 2;
            thumb.setBounds(left, top, left + thumbSize, top + thumbSize);
            thumb.draw(canvas);
        }

        @Override public void setAlpha(int alpha) { track.setAlpha(alpha); thumb.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(@Nullable ColorFilter colorFilter) {
            track.setColorFilter(colorFilter);
            thumb.setColorFilter(colorFilter);
            invalidateSelf();
        }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    static final class TrackDrawable extends Drawable {
        private final float density;
        private final int widthPx;
        private final int heightPx;
        private final boolean isTv;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint washPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint specularPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF trackRect = new RectF();
        private final RectF tickRect = new RectF();
        private final Path clipPath = new Path();
        private boolean checked;
        private boolean enabled = true;
        private boolean rowFocused;
        private int alpha = 255;

        TrackDrawable(Context context, boolean isTv) {
            this.density = context.getResources().getDisplayMetrics().density;
            this.isTv = isTv;
            this.widthPx = Math.round((isTv ? 58f : 50f) * density);
            this.heightPx = Math.round((isTv ? 34f : 30f) * density);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(Math.max(1f, density));
            specularPaint.setStyle(Paint.Style.STROKE);
            specularPaint.setStrokeWidth(Math.max(1f, density));
            specularPaint.setStrokeCap(Paint.Cap.ROUND);
        }

        void setRowFocused(boolean focused) {
            if (this.rowFocused != focused) {
                this.rowFocused = focused;
                invalidateSelf();
            }
        }

        @Override public int getIntrinsicWidth() { return widthPx; }
        @Override public int getIntrinsicHeight() { return heightPx; }
        @Override public boolean isStateful() { return true; }

        @Override protected boolean onStateChange(int[] stateSet) {
            boolean nextChecked = false;
            boolean nextEnabled = false;
            for (int s : stateSet) {
                if (s == android.R.attr.state_checked) nextChecked = true;
                if (s == android.R.attr.state_enabled) nextEnabled = true;
            }
            if (nextChecked != checked || nextEnabled != enabled) {
                checked = nextChecked;
                enabled = nextEnabled;
                invalidateSelf();
                return true;
            }
            return false;
        }

        @Override public void draw(@NonNull Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            float cx = b.exactCenterX();
            float cy = b.exactCenterY();
            float w = Math.min(b.width(), widthPx);
            float h = Math.min(b.height(), heightPx);
            if (w <= 0f || h <= 0f) return;
            float halfStroke = strokePaint.getStrokeWidth() * 0.5f;
            trackRect.set(cx - w * 0.5f + halfStroke, cy - h * 0.5f + halfStroke,
                    cx + w * 0.5f - halfStroke, cy + h * 0.5f - halfStroke);
            float radius = trackRect.height() * 0.5f;
            float alphaFactor = (alpha / 255f) * (enabled ? 1f : 0.45f);

            int save = canvas.save();
            clipPath.reset();
            clipPath.addRoundRect(trackRect, radius, radius, Path.Direction.CW);

            if (checked) {
                // Luminous frosted silver Liquid Glass base + top/bottom refraction wash
                fillPaint.setColor(rowFocused ? 0x7AB0BACA : 0x708E96A6);
                fillPaint.setAlpha(Math.round(fillPaint.getAlpha() * alphaFactor));
                canvas.drawRoundRect(trackRect, radius, radius, fillPaint);

                int topWash = rowFocused ? 0x6BFFFFFF : 0x5CFFFFFF;
                int midWash = rowFocused ? 0x2EFFFFFF : 0x24FFFFFF;
                int botWash = rowFocused ? 0x47FFFFFF : 0x38FFFFFF;
                washPaint.setShader(new LinearGradient(
                        0f, trackRect.top, 0f, trackRect.bottom,
                        new int[]{topWash, midWash, botWash},
                        new float[]{0f, 0.54f, 1f},
                        Shader.TileMode.CLAMP));
                washPaint.setAlpha(Math.round(255 * alphaFactor));
                canvas.drawRoundRect(trackRect, radius, radius, washPaint);

                // Crisp top mirror specular rim inside the capsule
                canvas.save();
                canvas.clipPath(clipPath);
                specularPaint.setColor(0xA8FFFFFF);
                specularPaint.setAlpha(Math.round(0xA8 * alphaFactor));
                float insetX = radius * 0.65f;
                canvas.drawLine(trackRect.left + insetX, trackRect.top + density * 0.8f,
                        trackRect.right - insetX, trackRect.top + density * 0.8f, specularPaint);
                canvas.restore();

                // Glass outer border
                strokePaint.setColor(rowFocused ? 0xADFFFFFF : 0x80FFFFFF);
                strokePaint.setAlpha(Math.round(strokePaint.getAlpha() * alphaFactor));
                canvas.drawRoundRect(trackRect, radius, radius, strokePaint);

                // Left-side subtle vertical '|' ON indicator tick (high contrast + colorblind safe)
                float tickW = (isTv ? 2f : 1.5f) * density;
                float tickH = (isTv ? 11f : 9f) * density;
                float tickLeft = trackRect.left + (isTv ? 12.5f : 10.5f) * density;
                tickRect.set(tickLeft, cy - tickH * 0.5f, tickLeft + tickW, cy + tickH * 0.5f);
                tickPaint.setColor(0xB8FFFFFF);
                tickPaint.setAlpha(Math.round(0xB8 * alphaFactor));
                canvas.drawRoundRect(tickRect, tickW * 0.5f, tickW * 0.5f, tickPaint);
            } else {
                // Recessed smoked dark glass cavity
                fillPaint.setColor(rowFocused ? 0x750A0C10 : 0x0FFFFFFF);
                fillPaint.setAlpha(Math.round(fillPaint.getAlpha() * alphaFactor));
                canvas.drawRoundRect(trackRect, radius, radius, fillPaint);

                // Subtle recessed top inner shadow
                washPaint.setShader(new LinearGradient(
                        0f, trackRect.top, 0f, trackRect.top + trackRect.height() * 0.45f,
                        0x4D000000, 0x00000000, Shader.TileMode.CLAMP));
                washPaint.setAlpha(Math.round(255 * alphaFactor));
                canvas.drawRoundRect(trackRect, radius, radius, washPaint);

                strokePaint.setColor(rowFocused ? 0x3DFFFFFF : 0x24FFFFFF);
                strokePaint.setAlpha(Math.round(strokePaint.getAlpha() * alphaFactor));
                canvas.drawRoundRect(trackRect, radius, radius, strokePaint);
            }
            canvas.restoreToCount(save);
        }

        @Override public void setAlpha(int alpha) { this.alpha = alpha; invalidateSelf(); }
        @Override public void setColorFilter(@Nullable ColorFilter colorFilter) {
            fillPaint.setColorFilter(colorFilter);
            invalidateSelf();
        }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    static final class ThumbDrawable extends Drawable {
        private final float density;
        private final int containerPx;
        private final float diameterPx;
        private final float marginPx;
        private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF thumbRect = new RectF();
        private boolean checked;
        private boolean pressed;
        private boolean enabled = true;
        private int alpha = 255;

        ThumbDrawable(Context context, boolean isTv) {
            this.density = context.getResources().getDisplayMetrics().density;
            this.diameterPx = (isTv ? 26f : 22f) * density;
            this.marginPx = 4f * density;
            this.containerPx = Math.round(diameterPx + marginPx * 2f);
            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStrokeWidth(Math.max(0.75f, 0.75f * density));
        }

        @Override public int getIntrinsicWidth() { return containerPx; }
        @Override public int getIntrinsicHeight() { return containerPx; }
        @Override public boolean isStateful() { return true; }

        @Override protected boolean onStateChange(int[] stateSet) {
            boolean nextChecked = false;
            boolean nextPressed = false;
            boolean nextEnabled = false;
            for (int s : stateSet) {
                if (s == android.R.attr.state_checked) nextChecked = true;
                if (s == android.R.attr.state_pressed) nextPressed = true;
                if (s == android.R.attr.state_enabled) nextEnabled = true;
            }
            if (nextChecked != checked || nextPressed != pressed || nextEnabled != enabled) {
                checked = nextChecked;
                pressed = nextPressed;
                enabled = nextEnabled;
                invalidateSelf();
                return true;
            }
            return false;
        }

        @Override public void draw(@NonNull Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            float cx = b.exactCenterX();
            float cy = b.exactCenterY();
            float stretch = pressed ? 3f * density : 0f;
            float w = diameterPx + stretch;
            float h = diameterPx;
            float dx = checked ? -stretch * 0.5f : stretch * 0.5f;
            thumbRect.set(cx + dx - w * 0.5f, cy - h * 0.5f, cx + dx + w * 0.5f, cy + h * 0.5f);
            float radius = h * 0.5f;
            float alphaFactor = (alpha / 255f) * (enabled ? 1f : 0.45f);

            // Soft ambient shadow beneath the thumb
            shadowPaint.setColor(0x5A000000);
            shadowPaint.setAlpha(Math.round(0x5A * alphaFactor));
            RectF shadow = new RectF(thumbRect);
            shadow.offset(0f, 1.5f * density);
            canvas.drawRoundRect(shadow, radius, radius, shadowPaint);

            if (checked) {
                fillPaint.setShader(null);
                fillPaint.setColor(0xFFFFFFFF);
                fillPaint.setAlpha(Math.round(255 * alphaFactor));
                canvas.drawRoundRect(thumbRect, radius, radius, fillPaint);

                rimPaint.setColor(0xEBFFFFFF);
                rimPaint.setAlpha(Math.round(0xEB * alphaFactor));
                canvas.drawRoundRect(thumbRect, radius, radius, rimPaint);
            } else {
                fillPaint.setShader(new LinearGradient(
                        0f, thumbRect.top, 0f, thumbRect.bottom,
                        0xFFB4B6C0, 0xFF8C8E98, Shader.TileMode.CLAMP));
                fillPaint.setAlpha(Math.round(255 * alphaFactor));
                canvas.drawRoundRect(thumbRect, radius, radius, fillPaint);

                rimPaint.setColor(0x5CFFFFFF);
                rimPaint.setAlpha(Math.round(0x5C * alphaFactor));
                canvas.drawRoundRect(thumbRect, radius, radius, rimPaint);
            }
        }

        @Override public void setAlpha(int alpha) { this.alpha = alpha; invalidateSelf(); }
        @Override public void setColorFilter(@Nullable ColorFilter colorFilter) {
            fillPaint.setColorFilter(colorFilter);
            invalidateSelf();
        }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
