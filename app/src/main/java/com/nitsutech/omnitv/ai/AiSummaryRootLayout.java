package com.nitsutech.omnitv.ai;

import android.content.Context;
import android.util.AttributeSet;
import android.view.KeyEvent;
import android.widget.FrameLayout;

public class AiSummaryRootLayout extends FrameLayout {
    private boolean inDispatch = false;

    public AiSummaryRootLayout(Context context) {
        super(context);
    }

    public AiSummaryRootLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public AiSummaryRootLayout(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (inDispatch || AiSummaryOverlay.getInstance().isDispatchingOverlayKey()) {
            return super.dispatchKeyEvent(event);
        }
        inDispatch = true;
        try {
            if (AiSummaryOverlay.getInstance().onKeyEvent(event)) {
                return true;
            }
            return super.dispatchKeyEvent(event);
        } finally {
            inDispatch = false;
        }
    }
}
