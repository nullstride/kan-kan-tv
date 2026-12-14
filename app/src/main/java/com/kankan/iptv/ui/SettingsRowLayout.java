package com.kankan.iptv.ui;

import android.content.Context;
import android.util.AttributeSet;
import android.view.KeyEvent;
import android.widget.LinearLayout;
import androidx.annotation.Nullable;

/**
 * Single-focus settings row / tab container:
 * - Blocks descendant views from stealing TV focus away from the Liquid Glass row surface
 * - Routes direct key events to OnKeyListener consistently even when invoked programmatically
 */
public class SettingsRowLayout extends LinearLayout {
    @Nullable private OnKeyListener directKeyListener;

    public SettingsRowLayout(Context context) {
        super(context);
        init();
    }

    public SettingsRowLayout(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public SettingsRowLayout(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
    }

    @Override
    public void setOnKeyListener(@Nullable OnKeyListener l) {
        this.directKeyListener = l;
        super.setOnKeyListener(l);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (directKeyListener != null && isEnabled()
                && directKeyListener.onKey(this, event.getKeyCode(), event)) {
            return true;
        }
        return super.dispatchKeyEvent(event);
    }
}
