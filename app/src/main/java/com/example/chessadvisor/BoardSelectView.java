package com.example.chessadvisor;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;

/** Full-screen overlay: the person drags a box over the chess board, edge to edge. */
final class BoardSelectView extends View {
    interface Listener {
        /** Called with the box in screen pixels, or null when the drag was too small. */
        void onSelected(Rect screenRect);
    }

    private static final int MIN_SIZE = 200;

    private final Listener listener;
    private final Paint edge = new Paint();
    private final Paint text = new Paint();
    private float lx0, ly0, lx1, ly1;
    private float rx0, ry0, rx1, ry1;
    private boolean dragging;

    BoardSelectView(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(4f);
        edge.setColor(0xFF00E676);
        text.setColor(0xFFFFFFFF);
        text.setTextSize(44f);
        text.setAntiAlias(true);
        text.setShadowLayer(6f, 0f, 0f, 0xFF000000);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.drawColor(0x66000000);
        canvas.drawText("Drag a box over the board, edge to edge", 40f, 160f, text);
        if (dragging) {
            canvas.drawRect(Math.min(lx0, lx1), Math.min(ly0, ly1), Math.max(lx0, lx1), Math.max(ly0, ly1), edge);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lx0 = lx1 = e.getX();
                ly0 = ly1 = e.getY();
                rx0 = rx1 = e.getRawX();
                ry0 = ry1 = e.getRawY();
                dragging = true;
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                lx1 = e.getX();
                ly1 = e.getY();
                rx1 = e.getRawX();
                ry1 = e.getRawY();
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
                rx1 = e.getRawX();
                ry1 = e.getRawY();
                dragging = false;
                Rect r = new Rect((int) Math.min(rx0, rx1), (int) Math.min(ry0, ry1),
                        (int) Math.max(rx0, rx1), (int) Math.max(ry0, ry1));
                listener.onSelected(r.width() >= MIN_SIZE && r.height() >= MIN_SIZE ? r : null);
                return true;
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                listener.onSelected(null);
                return true;
            default:
                return true;
        }
    }
}
