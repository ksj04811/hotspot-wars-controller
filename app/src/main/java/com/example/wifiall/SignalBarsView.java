package com.example.wifiall;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

final class SignalBarsView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int bars = 1;
    private final int active = 0xFF087D74;
    private final int inactive = 0xFFD8E2E5;

    SignalBarsView(Context context) {
        super(context);
    }

    void setBars(int bars) {
        this.bars = bars;
        setContentDescription("신호 " + bars + "칸");
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float width = dp(5);
        float gap = dp(3);
        float left = (getWidth() - (width * 4 + gap * 3)) / 2f;
        float bottom = getHeight() / 2f + dp(10);
        for (int i = 0; i < 4; i++) {
            float height = dp(6 + i * 5);
            float x = left + i * (width + gap);
            paint.setColor(i < bars ? active : inactive);
            canvas.drawRoundRect(x, bottom - height, x + width, bottom, dp(2), dp(2), paint);
        }
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
