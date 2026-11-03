package com.kankan.iptv.ui;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

/** Action rows wrap at the available width instead of clipping enlarged labels. */
public final class FlowLayout extends ViewGroup {
    private final int gap;

    public FlowLayout(Context context) { this(context, null); }

    public FlowLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
        gap = AdaptiveViews.dp(context, 8);
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int limit = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED
                ? Integer.MAX_VALUE : Math.max(0, MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight());
        int lineWidth = 0, lineHeight = 0, contentWidth = 0, contentHeight = 0;
        int state = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) continue;
            measureChildWithMargins(child, widthSpec, 0, heightSpec, 0);
            MarginLayoutParams p = (MarginLayoutParams) child.getLayoutParams();
            int width = child.getMeasuredWidth() + p.leftMargin + p.rightMargin;
            int height = child.getMeasuredHeight() + p.topMargin + p.bottomMargin;
            if (lineWidth > 0 && (long) lineWidth + gap + width > limit) {
                contentWidth = Math.max(contentWidth, lineWidth);
                contentHeight += lineHeight + gap;
                lineWidth = lineHeight = 0;
            }
            lineWidth += (lineWidth == 0 ? 0 : gap) + width;
            lineHeight = Math.max(lineHeight, height);
            state = combineMeasuredStates(state, child.getMeasuredState());
        }
        contentWidth = Math.max(contentWidth, lineWidth);
        contentHeight += lineHeight;
        setMeasuredDimension(resolveSizeAndState(Math.max(getSuggestedMinimumWidth(),
                contentWidth + getPaddingLeft() + getPaddingRight()), widthSpec, state),
                resolveSizeAndState(Math.max(getSuggestedMinimumHeight(),
                contentHeight + getPaddingTop() + getPaddingBottom()), heightSpec,
                state << MEASURED_HEIGHT_STATE_SHIFT));
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int limit = Math.max(0, getWidth() - getPaddingLeft() - getPaddingRight());
        int x = 0, y = getPaddingTop(), lineHeight = 0;
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) continue;
            MarginLayoutParams p = (MarginLayoutParams) child.getLayoutParams();
            int width = child.getMeasuredWidth() + p.leftMargin + p.rightMargin;
            int height = child.getMeasuredHeight() + p.topMargin + p.bottomMargin;
            if (x > 0 && x + gap + width > limit) {
                y += lineHeight + gap;
                x = lineHeight = 0;
            }
            if (x > 0) x += gap;
            int childLeft = rtl ? getWidth() - getPaddingRight() - x - p.rightMargin - child.getMeasuredWidth()
                    : getPaddingLeft() + x + p.leftMargin;
            int childTop = y + p.topMargin;
            child.layout(childLeft, childTop, childLeft + child.getMeasuredWidth(), childTop + child.getMeasuredHeight());
            x += width;
            lineHeight = Math.max(lineHeight, height);
        }
    }

    @Override protected LayoutParams generateDefaultLayoutParams() {
        return new MarginLayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
    }
    @Override public LayoutParams generateLayoutParams(AttributeSet attrs) {
        return new MarginLayoutParams(getContext(), attrs);
    }
    @Override protected LayoutParams generateLayoutParams(LayoutParams p) {
        return p instanceof MarginLayoutParams ? new MarginLayoutParams((MarginLayoutParams) p) : new MarginLayoutParams(p);
    }
    @Override protected boolean checkLayoutParams(LayoutParams p) { return p instanceof MarginLayoutParams; }
}
