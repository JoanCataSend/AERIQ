package com.aeriq.app.ui;

import android.content.Context;
import android.graphics.Rect;
import android.util.AttributeSet;
import android.widget.ScrollView;

/** Keeps focused controls above the floating navigation or the keyboard. */
public final class InsetScrollView extends ScrollView {
    // ----------------------------------------------------------------
    //
    // + context: Contexto, attributes: AttributeSet
    //     -->
    //         InsetScrollView() -->
    //
    // ----------------------------------------------------------------
    public InsetScrollView(Context context, AttributeSet attributes) { super(context, attributes); }

    // ----------------------------------------------------------------
    //
    // + rect: Rect
    //     -->
    //         computeScrollDeltaToGetChildRectOnScreen() <--
    //     <--
    // Z
    //
    // ----------------------------------------------------------------
    @Override protected int computeScrollDeltaToGetChildRectOnScreen(Rect rect) {
        if (getChildCount() == 0) return 0;
        int top = getScrollY() + getPaddingTop();
        int bottom = getScrollY() + getHeight() - getPaddingBottom();
        int available = Math.max(1, bottom - top);
        int delta = 0;
        if (rect.bottom > bottom && rect.top > top) {
            delta = rect.height() > available ? rect.top - top : rect.bottom - bottom;
        } else if (rect.top < top && rect.bottom < bottom) {
            delta = rect.height() > available ? rect.bottom - bottom : rect.top - top;
        }
        int max = Math.max(0, getChildAt(0).getBottom() + getPaddingBottom() - getHeight());
        return Math.max(-getScrollY(), Math.min(delta, max - getScrollY()));
    }
}
