package com.lumalink.transfer;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import java.util.EnumMap;
import java.util.Map;

/** 用 ZXing 把文本编码成二维码并按整数格绘制（含四边各 4 模块的白色静区）。 */
public final class QrView extends View {
    private BitMatrix matrix;
    private final Paint paint = new Paint();

    public QrView(Context context, AttributeSet attrs) {
        super(context, attrs);
        paint.setAntiAlias(false);
        paint.setColor(0xFF0B1220);
        setBackgroundColor(0xFFFFFFFF);
    }

    public void setContent(String text) {
        if (text == null || text.length() == 0) {
            matrix = null;
            invalidate();
            return;
        }
        try {
            Map<EncodeHintType, Object> hints = new EnumMap<EncodeHintType, Object>(EncodeHintType.class);
            hints.put(EncodeHintType.MARGIN, 0);
            hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
            hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
            matrix = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints);
        } catch (Throwable t) {
            matrix = null;
        }
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        int h = MeasureSpec.getSize(heightMeasureSpec);
        int s = Math.min(w, h);
        if (s <= 0) s = 240;
        setMeasuredDimension(s, s);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (matrix == null) return;
        int w = getWidth();
        int h = getHeight();
        int n = matrix.getWidth();
        float total = n + 8f; // 四边各 4 个模块的静区
        float cell = Math.min(w, h) / total;
        float ox = (w - cell * total) / 2f + cell * 4f;
        float oy = (h - cell * total) / 2f + cell * 4f;
        for (int y = 0; y < n; y++) {
            int x = 0;
            while (x < n) {
                if (!matrix.get(x, y)) {
                    x++;
                    continue;
                }
                int start = x;
                while (x < n && matrix.get(x, y)) x++;
                canvas.drawRect(ox + start * cell, oy + y * cell,
                        ox + x * cell + 0.5f, oy + (y + 1) * cell + 0.5f, paint);
            }
        }
    }
}