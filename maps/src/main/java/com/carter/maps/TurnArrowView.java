package com.carter.maps;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Draws a maneuver arrow for a Valhalla maneuver type (turns, ramps, U-turns, roundabouts, arrival). */
public class TurnArrowView extends View {
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG), faint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int type = 8;

    public TurnArrowView(Context c, int color) {
        super(c);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setColor(color);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(color);
        faint.set(stroke);
        faint.setAlpha(90);
    }

    public void setType(int t) { if (t != type) { type = t; invalidate(); } }

    /** Degrees: 0 straight, +right, -left; 180/-180 U-turns. */
    static float angle(int t) {
        switch (t) {
            case 9: case 18: case 20: return 45;
            case 10: return 90;
            case 11: return 135;
            case 12: return 180;
            case 13: return -180;
            case 14: return -135;
            case 15: return -90;
            case 16: case 19: case 21: return -45;
            case 23: case 37: return 28;
            case 24: case 38: return -28;
            case 26: case 27: return 90;
            default: return 0;
        }
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), s = Math.min(w, h);
        float cx = w / 2, sw = s * 0.12f;
        stroke.setStrokeWidth(sw);
        faint.setStrokeWidth(sw);

        if (type == 4 || type == 5 || type == 6) { // destination pin
            float r = s * 0.22f, py = h * 0.38f;
            Path pin = new Path();
            pin.addCircle(cx, py, r, Path.Direction.CW);
            pin.moveTo(cx - r * 0.86f, py + r * 0.5f);
            pin.lineTo(cx, h * 0.88f);
            pin.lineTo(cx + r * 0.86f, py + r * 0.5f);
            pin.close();
            c.drawPath(pin, fill);
            Paint hole = new Paint(Paint.ANTI_ALIAS_FLAG);
            hole.setColor(0xFF1C1C1E);
            c.drawCircle(cx, py, r * 0.42f, hole);
            return;
        }

        float a = angle(type);
        float bottom = h * 0.92f, pivotY = h * 0.52f;
        if (type == 26 || type == 27) { // roundabout ring
            float r = s * 0.17f;
            c.drawCircle(cx, pivotY, r, faint);
            c.drawLine(cx, bottom, cx, pivotY + r, stroke);
            drawHead(c, cx + r, pivotY, 90, s);
            Path p = new Path();
            p.moveTo(cx + r, pivotY);
            p.lineTo(cx + r + s * 0.18f, pivotY);
            c.drawPath(p, stroke);
            drawHead(c, cx + r + s * 0.24f, pivotY, 90, s);
            return;
        }
        if (Math.abs(a) == 180) { // U-turn
            float dir = a > 0 ? 1 : -1, r = s * 0.17f;
            float x1 = cx - dir * r, x2 = cx + dir * r, top = h * 0.32f;
            Path p = new Path();
            p.moveTo(x1, bottom);
            p.lineTo(x1, top + r);
            RectF arc = new RectF(Math.min(x1, x2), top, Math.max(x1, x2), top + 2 * r);
            // Over the top from x1 to x2: a right U-turn starts at the arc's left point (180°) and sweeps
            // clockwise; a left one starts at its right point (0°) and sweeps counter-clockwise. Starting a
            // left U-turn at 180° drew the bottom half instead (a cup with a line across it).
            p.arcTo(arc, dir > 0 ? 180 : 0, dir * 180, false);
            p.lineTo(x2, h * 0.62f);
            c.drawPath(p, stroke);
            drawHead(c, x2, h * 0.70f, 180, s);
            return;
        }
        // stem, then bend toward the turn
        float len = s * (Math.abs(a) > 100 ? 0.26f : 0.34f);
        double rad = Math.toRadians(a);
        float ex = cx + (float) (Math.sin(rad) * len), ey = pivotY - (float) (Math.cos(rad) * len);
        if (a == 0) { pivotY = h * 0.6f; ey = h * 0.22f; }
        // the road you are leaving continues faintly for ramps/forks
        if (type >= 17 && type <= 24 || type == 37 || type == 38) c.drawLine(cx, pivotY, cx, h * 0.15f, faint);
        Path p = new Path();
        p.moveTo(cx, bottom);
        p.lineTo(cx, pivotY);
        p.lineTo(ex, ey);
        c.drawPath(p, stroke);
        drawHead(c, ex + (float) Math.sin(rad) * s * 0.05f, ey - (float) Math.cos(rad) * s * 0.05f, a, s);
    }

    private void drawHead(Canvas c, float x, float y, float deg, float s) {
        float L = s * 0.2f, W = s * 0.15f;
        c.save();
        c.rotate(deg, x, y);
        Path head = new Path();
        head.moveTo(x, y - L * 0.55f);
        head.lineTo(x + W, y + L * 0.45f);
        head.lineTo(x - W, y + L * 0.45f);
        head.close();
        c.drawPath(head, fill);
        c.restore();
    }
}
