package com.alair.littlekitchen

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader

/**
 * Hand-drawn kitchen props and the parent cartoon (original artwork,
 * MIT like MonsterRenderer in the sibling projects): pot, cutting board,
 * rounded cartoon knife, faucet + sink, sponge, plate / bowls / tray,
 * wooden spoon and the parent face with its exaggerated reactions.
 *
 * Everything draws centered at (cx, cy) with size [r] and picks its own
 * soft, high-saturation kid palette - no outlines sharper than a
 * rounded corner anywhere.
 */
class KitchenRenderer(private val density: Float) {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    private val path = Path()

    // ---------------------------------------------------------------- pot

    /**
     * A pot / pan seen from a slight top angle. [tint] differentiates
     * pot (dark) vs pan vs bowl colours. [open] draws the interior.
     */
    fun drawPot(canvas: Canvas, cx: Float, cy: Float, r: Float,
                tint: Int = 0xFF607D8B.toInt()) {
        canvas.save()
        canvas.translate(cx, cy)
        // handles
        strokePaint.color = 0xFF455A64.toInt()
        strokePaint.strokeWidth = r * 0.16f
        canvas.drawLine(-r * 0.92f, -r * 0.18f, -r * 0.62f, -r * 0.10f, strokePaint)
        canvas.drawLine(r * 0.92f, -r * 0.18f, r * 0.62f, -r * 0.10f, strokePaint)
        // body
        fillPaint.color = tint
        val body = RectF(-r * 0.78f, -r * 0.30f, r * 0.78f, r * 0.72f)
        canvas.drawRoundRect(body, r * 0.22f, r * 0.22f, fillPaint)
        // interior
        fillPaint.color = 0xFF37474F.toInt()
        canvas.drawOval(RectF(-r * 0.72f, -r * 0.34f, r * 0.72f, r * 0.10f), fillPaint)
        // rim highlight
        strokePaint.color = 0xFF90A4AE.toInt()
        strokePaint.strokeWidth = r * 0.06f
        canvas.drawOval(RectF(-r * 0.72f, -r * 0.34f, r * 0.72f, r * 0.10f), strokePaint)
        canvas.restore()
    }

    /** The food surface center of a pot drawn by [drawPot]. */
    fun potFoodCy(cy: Float, r: Float): Float = cy - r * 0.12f

    // ---------------------------------------------------------------- board & knife

    fun drawBoard(canvas: Canvas, cx: Float, cy: Float, w: Float, h: Float) {
        canvas.save()
        canvas.translate(cx, cy)
        fillPaint.color = 0xFFE8B978.toInt()
        val rect = RectF(-w / 2, -h / 2, w / 2, h / 2)
        canvas.drawRoundRect(rect, h * 0.35f, h * 0.35f, fillPaint)
        fillPaint.color = 0xFFD9A867.toInt()
        canvas.drawRoundRect(RectF(-w / 2, h * 0.18f, w / 2, h / 2),
            h * 0.35f, h * 0.35f, fillPaint)
        // wood lines
        strokePaint.color = 0xFFC4924F.toInt()
        strokePaint.strokeWidth = h * 0.05f
        canvas.drawLine(-w * 0.36f, -h * 0.18f, w * 0.36f, -h * 0.18f, strokePaint)
        canvas.drawLine(-w * 0.30f, h * 0.02f, w * 0.30f, h * 0.02f, strokePaint)
        canvas.restore()
    }

    /** Rounded cartoon knife: soft gray blade, wooden handle, no sharp tip. */
    fun drawKnife(canvas: Canvas, cx: Float, cy: Float, r: Float,
                  angleDeg: Float = 0f) {
        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(angleDeg)
        // handle
        fillPaint.color = 0xFFB98054.toInt()
        canvas.drawRoundRect(RectF(-r * 0.16f, -r * 1.15f, r * 0.16f, -r * 0.42f),
            r * 0.12f, r * 0.12f, fillPaint)
        // blade (rounded rect, no point)
        fillPaint.color = 0xFFCFD8DC.toInt()
        canvas.drawRoundRect(RectF(-r * 0.42f, -r * 0.48f, r * 0.42f, r * 1.02f),
            r * 0.30f, r * 0.30f, fillPaint)
        // blade shine
        strokePaint.color = 0xFFECEFF1.toInt()
        strokePaint.strokeWidth = r * 0.10f
        canvas.drawLine(-r * 0.18f, -r * 0.28f, -r * 0.18f, r * 0.72f, strokePaint)
        canvas.restore()
    }

    // ---------------------------------------------------------------- sink & faucet

    fun drawSink(canvas: Canvas, left: Float, top: Float, right: Float, bottom: Float) {
        canvas.save()
        fillPaint.color = 0xFFB3D7E8.toInt()
        val rect = RectF(left, top, right, bottom)
        canvas.drawRoundRect(rect, (bottom - top) * 0.28f, (bottom - top) * 0.28f, fillPaint)
        fillPaint.color = 0xFF8FC3DE.toInt()
        val inner = RectF(left + (right - left) * 0.05f,
            top + (bottom - top) * 0.30f,
            right - (right - left) * 0.05f,
            bottom - (bottom - top) * 0.08f)
        canvas.drawRoundRect(inner, (bottom - top) * 0.22f, (bottom - top) * 0.22f, fillPaint)
        canvas.restore()
    }

    /**
     * The faucet above the sink. [running] adds the water stream.
     */
    fun drawFaucet(canvas: Canvas, cx: Float, cy: Float, r: Float,
                   running: Boolean = false, waterT: Float = 0f) {
        canvas.save()
        canvas.translate(cx, cy)
        strokePaint.color = 0xFF78909C.toInt()
        strokePaint.strokeWidth = r * 0.22f
        // vertical pipe then bend to spout
        path.reset()
        path.moveTo(0f, -r * 1.6f)
        path.lineTo(0f, -r * 0.6f)
        path.quadTo(0f, -r * 0.1f, -r * 0.55f, -r * 0.1f)
        canvas.drawPath(path, strokePaint)
        // spout end
        fillPaint.color = 0xFF607D8B.toInt()
        canvas.drawCircle(-r * 0.55f, -r * 0.1f, r * 0.16f, fillPaint)
        // handle
        fillPaint.color = 0xFFEF5350.toInt()
        canvas.drawRoundRect(RectF(r * 0.12f, -r * 1.75f, r * 0.52f, -r * 1.35f),
            r * 0.12f, r * 0.12f, fillPaint)
        if (running) {
            fillPaint.color = 0x997FC7F2.toInt()
            val wob = kotlin.math.sin(waterT * 9f) * r * 0.05f
            val stream = RectF(-r * 0.68f + wob, -r * 0.02f, -r * 0.42f + wob, r * 1.35f)
            canvas.drawRoundRect(stream, r * 0.13f, r * 0.13f, fillPaint)
            // splash dots
            fillPaint.color = 0xCCB3E5FC.toInt()
            canvas.drawCircle(-r * 0.55f + wob * 1.6f, r * 1.35f, r * 0.12f, fillPaint)
            canvas.drawCircle(-r * 0.30f + wob, r * 1.22f, r * 0.08f, fillPaint)
        }
        canvas.restore()
    }

    /** A chunky sponge. [wet] darkens it a touch and adds drips. */
    fun drawSponge(canvas: Canvas, cx: Float, cy: Float, r: Float,
                   wet: Boolean = false) {
        canvas.save()
        canvas.translate(cx, cy)
        fillPaint.color = if (wet) 0xFFFFD54F.toInt() else 0xFFFFE082.toInt()
        val rect = RectF(-r * 0.95f, -r * 0.55f, r * 0.95f, r * 0.55f)
        canvas.drawRoundRect(rect, r * 0.30f, r * 0.30f, fillPaint)
        // holes
        fillPaint.color = 0xFFE6BE3A.toInt()
        canvas.drawCircle(-r * 0.42f, -r * 0.12f, r * 0.12f, fillPaint)
        canvas.drawCircle(r * 0.20f, r * 0.16f, r * 0.10f, fillPaint)
        canvas.drawCircle(r * 0.52f, -r * 0.22f, r * 0.11f, fillPaint)
        canvas.drawCircle(-r * 0.10f, r * 0.24f, r * 0.09f, fillPaint)
        if (wet) {
            fillPaint.color = 0x887FC7F2.toInt()
            canvas.drawCircle(-r * 0.55f, r * 0.85f, r * 0.13f, fillPaint)
            canvas.drawCircle(r * 0.48f, r * 0.95f, r * 0.10f, fillPaint)
        }
        canvas.restore()
    }

    // ---------------------------------------------------------------- serving vessels

    fun drawPlate(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        canvas.save()
        canvas.translate(cx, cy)
        fillPaint.color = 0xFFF5F5F5.toInt()
        canvas.drawCircle(0f, 0f, r, fillPaint)
        fillPaint.color = 0xFFE0E0E0.toInt()
        canvas.drawCircle(0f, 0f, r * 0.78f, fillPaint)
        fillPaint.color = 0xFFF5F5F5.toInt()
        canvas.drawCircle(0f, 0f, r * 0.66f, fillPaint)
        canvas.restore()
    }

    fun drawSoupBowl(canvas: Canvas, cx: Float, cy: Float, r: Float,
                     steamT: Float = -1f) {
        canvas.save()
        canvas.translate(cx, cy)
        fillPaint.color = 0xFFFFF3E0.toInt()
        val body = RectF(-r * 0.95f, -r * 0.35f, r * 0.95f, r * 0.75f)
        canvas.drawRoundRect(body, r * 0.35f, r * 0.35f, fillPaint)
        fillPaint.color = 0xFFFFCC80.toInt()
        canvas.drawOval(RectF(-r * 0.88f, -r * 0.42f, r * 0.88f, r * 0.02f), fillPaint)
        fillPaint.color = 0xFFFFB74D.toInt()
        canvas.drawOval(RectF(-r * 0.74f, -r * 0.34f, r * 0.74f, -r * 0.02f), fillPaint)
        canvas.restore()
        if (steamT >= 0f) drawSteam(canvas, cx, cy - r * 0.5f, r * 0.55f, steamT)
    }

    fun drawGlassBowl(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        canvas.save()
        canvas.translate(cx, cy)
        fillPaint.color = 0xAAE1F5FE.toInt()
        val body = RectF(-r * 0.92f, -r * 0.30f, r * 0.92f, r * 0.80f)
        canvas.drawRoundRect(body, r * 0.38f, r * 0.38f, fillPaint)
        strokePaint.color = 0xFF81D4FA.toInt()
        strokePaint.strokeWidth = r * 0.08f
        canvas.drawRoundRect(body, r * 0.38f, r * 0.38f, strokePaint)
        strokePaint.color = 0xCCFFFFFF.toInt()
        canvas.drawLine(-r * 0.55f, -r * 0.12f, -r * 0.55f, r * 0.52f, strokePaint)
        canvas.restore()
    }

    fun drawBakeTray(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        canvas.save()
        canvas.translate(cx, cy)
        fillPaint.color = 0xFF90A4AE.toInt()
        val body = RectF(-r * 1.15f, -r * 0.72f, r * 1.15f, r * 0.72f)
        canvas.drawRoundRect(body, r * 0.22f, r * 0.22f, fillPaint)
        fillPaint.color = 0xFF78909C.toInt()
        canvas.drawRoundRect(RectF(-r * 1.02f, -r * 0.58f, r * 1.02f, r * 0.58f),
            r * 0.18f, r * 0.18f, fillPaint)
        canvas.restore()
    }

    fun drawNoodleBowl(canvas: Canvas, cx: Float, cy: Float, r: Float,
                       steamT: Float = -1f) {
        canvas.save()
        canvas.translate(cx, cy)
        fillPaint.color = 0xFFECEFF1.toInt()
        val body = RectF(-r * 0.98f, -r * 0.30f, r * 0.98f, r * 0.82f)
        canvas.drawRoundRect(body, r * 0.40f, r * 0.40f, fillPaint)
        fillPaint.color = 0xFFEF5350.toInt()
        canvas.drawRoundRect(RectF(-r * 0.86f, -r * 0.18f, r * 0.86f, r * 0.10f),
            r * 0.14f, r * 0.14f, fillPaint)
        fillPaint.color = 0xFFFFE0B2.toInt()
        canvas.drawOval(RectF(-r * 0.88f, -r * 0.38f, r * 0.88f, -r * 0.02f), fillPaint)
        canvas.restore()
        if (steamT >= 0f) drawSteam(canvas, cx, cy - r * 0.5f, r * 0.55f, steamT)
    }

    /** Three wavy steam ribbons. */
    fun drawSteam(canvas: Canvas, cx: Float, cy: Float, r: Float, t: Float) {
        strokePaint.color = 0x99FFFFFF.toInt()
        strokePaint.strokeWidth = r * 0.16f
        canvas.save()
        for (i in -1..1) {
            val x = cx + i * r * 0.55f
            val rise = ((t * 0.35f + i * 0.33f) % 1f)
            val y = cy - rise * r * 1.6f
            val alpha = ((1f - rise) * 150).toInt()
            strokePaint.color = (alpha shl 24) or 0x00FFFFFF
            path.reset()
            path.moveTo(x, y + r * 0.6f)
            path.quadTo(x + r * 0.22f, y + r * 0.25f, x, y)
            canvas.drawPath(path, strokePaint)
        }
        canvas.restore()
    }

    // ---------------------------------------------------------------- wooden spoon

    fun drawSpoon(canvas: Canvas, cx: Float, cy: Float, r: Float,
                  angleDeg: Float = 0f) {
        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(angleDeg)
        fillPaint.color = 0xFFB98054.toInt()
        canvas.drawRoundRect(RectF(-r * 0.11f, -r * 1.15f, r * 0.11f, r * 0.35f),
            r * 0.10f, r * 0.10f, fillPaint)
        fillPaint.color = 0xFFA9713F.toInt()
        canvas.drawOval(RectF(-r * 0.34f, r * 0.22f, r * 0.34f, r * 1.05f), fillPaint)
        canvas.restore()
    }

    // ---------------------------------------------------------------- parent cartoon

    /**
     * The parent face. [openMouth] = the "ahh" bite moment, [happy] =
     * the exaggerated praise reaction (star eyes + blush), [jumpY] hops
     * the whole head.
     */
    fun drawParent(canvas: Canvas, cx: Float, cy: Float, r: Float,
                   openMouth: Boolean = false, happy: Boolean = false,
                   jumpY: Float = 0f) {
        canvas.save()
        canvas.translate(cx, cy + jumpY)
        // hair
        fillPaint.color = 0xFF5D4037.toInt()
        canvas.drawArc(RectF(-r * 1.02f, -r * 1.02f, r * 1.02f, r * 1.02f),
            180f, 180f, true, fillPaint)
        // face
        fillPaint.color = 0xFFFFE0B2.toInt()
        canvas.drawCircle(0f, 0f, r, fillPaint)
        // fringe
        fillPaint.color = 0xFF5D4037.toInt()
        path.reset()
        path.moveTo(-r * 0.98f, -r * 0.18f)
        path.quadTo(-r * 0.6f, -r * 1.05f, 0f, -r * 0.92f)
        path.quadTo(r * 0.6f, -r * 1.05f, r * 0.98f, -r * 0.18f)
        path.quadTo(r * 0.5f, -r * 0.52f, 0f, -r * 0.42f)
        path.quadTo(-r * 0.5f, -r * 0.52f, -r * 0.98f, -r * 0.18f)
        path.close()
        canvas.drawPath(path, fillPaint)
        if (happy) {
            // star eyes
            drawStar(canvas, -r * 0.38f, -r * 0.05f, r * 0.26f, 0xFFFFD54F.toInt())
            drawStar(canvas, r * 0.38f, -r * 0.05f, r * 0.26f, 0xFFFFD54F.toInt())
            // blush
            fillPaint.color = 0x66FF8A80.toInt()
            canvas.drawCircle(-r * 0.62f, r * 0.30f, r * 0.18f, fillPaint)
            canvas.drawCircle(r * 0.62f, r * 0.30f, r * 0.18f, fillPaint)
        } else {
            // normal round eyes
            fillPaint.color = Color.WHITE
            canvas.drawOval(RectF(-r * 0.52f, -r * 0.24f, -r * 0.20f, r * 0.10f), fillPaint)
            canvas.drawOval(RectF(r * 0.20f, -r * 0.24f, r * 0.52f, r * 0.10f), fillPaint)
            fillPaint.color = 0xFF3E2723.toInt()
            canvas.drawCircle(-r * 0.36f, -r * 0.06f, r * 0.11f, fillPaint)
            canvas.drawCircle(r * 0.36f, -r * 0.06f, r * 0.11f, fillPaint)
        }
        // mouth
        if (openMouth) {
            fillPaint.color = 0xFFD84315.toInt()
            canvas.drawOval(RectF(-r * 0.34f, r * 0.32f, r * 0.34f, r * 0.92f), fillPaint)
            fillPaint.color = 0xFFEF9A9A.toInt()
            canvas.drawOval(RectF(-r * 0.18f, r * 0.62f, r * 0.18f, r * 0.88f), fillPaint)
        } else {
            strokePaint.color = 0xFF6D4C41.toInt()
            strokePaint.strokeWidth = r * 0.10f
            path.reset()
            path.moveTo(-r * 0.28f, r * 0.52f)
            path.quadTo(0f, r * 0.78f, r * 0.28f, r * 0.52f)
            canvas.drawPath(path, strokePaint)
        }
        canvas.restore()
    }

    /** Little yellow star (praise / progress markers). */
    fun drawStar(canvas: Canvas, cx: Float, cy: Float, r: Float,
                 color: Int = 0xFFFFD54F.toInt()) {
        fillPaint.color = color
        path.reset()
        for (i in 0 until 10) {
            val ang = Math.PI / 5 * i - Math.PI / 2
            val rad = if (i % 2 == 0) r else r * 0.45f
            val x = cx + (kotlin.math.cos(ang) * rad).toFloat()
            val y = cy + (kotlin.math.sin(ang) * rad).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        canvas.drawPath(path, fillPaint)
    }

    /** Water-drop progress marker; [filled] paints it solid. */
    fun drawDrop(canvas: Canvas, cx: Float, cy: Float, r: Float, filled: Boolean) {
        fillPaint.color = if (filled) 0xFF4FC3F7.toInt() else 0x554FC3F7
        path.reset()
        path.moveTo(cx, cy - r)
        path.quadTo(cx + r * 0.95f, cy + r * 0.15f, cx, cy + r)
        path.quadTo(cx - r * 0.95f, cy + r * 0.15f, cx, cy - r)
        path.close()
        canvas.drawPath(path, fillPaint)
    }
}
