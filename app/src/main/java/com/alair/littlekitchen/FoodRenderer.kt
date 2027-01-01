package com.alair.littlekitchen

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.hypot

/**
 * Draws the 12 cooking ingredients.
 *
 * The 10 produce silhouettes come from [FoodPaths] - converted by
 * scripts/gen_foods.py from the Twemoji emoji SVGs (CC-BY 4.0), so every
 * ingredient looks like the emoji kids already recognize. Flour and sugar
 * are original little sacks drawn by hand here (like MonsterRenderer in
 * the sibling projects). Each ingredient draws into a unit box (extent
 * ~1) scaled by the caller's [r].
 */
class FoodRenderer(private val density: Float) {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    /** foods[id] = parts (back to front), from the generated FoodPaths. */
    private val foods: Array<List<FoodPart>> = FoodPaths.foods

    /** Signature color of an ingredient (its main body). */
    fun color(food: Int): Int = when (food) {
        FLOUR -> 0xFFF3E5C8.toInt()
        SUGAR -> 0xFFFFF3D6.toInt()
        else -> foods.getOrNull(food)?.firstOrNull()?.color ?: 0xFFFF7043.toInt()
    }

    /**
     * Draw an ingredient centered at (cx, cy) with extent [r].
     */
    fun draw(canvas: Canvas, food: Int, cx: Float, cy: Float, r: Float) {
        when (food) {
            FLOUR -> drawSack(canvas, cx, cy, r, 0xFFF3E5C8.toInt(), 0xFFE8D3AC.toInt())
            SUGAR -> drawSack(canvas, cx, cy, r, 0xFFFFFBEA.toInt(), 0xFFF6E7C4.toInt())
            else -> {
                val parts = foods.getOrNull(food) ?: return
                if (parts.isEmpty()) return
                canvas.save()
                canvas.translate(cx, cy)
                canvas.scale(r, r)
                for (p in parts) {
                    fillPaint.color = p.color
                    canvas.drawPath(p.path, fillPaint)
                }
                canvas.restore()
            }
        }
    }

    /** A cute little ingredient sack (flour / sugar). */
    private fun drawSack(canvas: Canvas, cx: Float, cy: Float, r: Float,
                         body: Int, shade: Int) {
        canvas.save()
        canvas.translate(cx, cy)
        // body
        fillPaint.color = body
        val rect = RectF(-r * 0.62f, -r * 0.42f, r * 0.62f, r * 0.92f)
        canvas.drawRoundRect(rect, r * 0.28f, r * 0.28f, fillPaint)
        // shading band
        fillPaint.color = shade
        val band = RectF(-r * 0.62f, r * 0.28f, r * 0.62f, r * 0.92f)
        canvas.drawRoundRect(band, r * 0.28f, r * 0.28f, fillPaint)
        // tied top
        fillPaint.color = shade
        val top = RectF(-r * 0.30f, -r * 0.78f, r * 0.30f, -r * 0.34f)
        canvas.drawRoundRect(top, r * 0.18f, r * 0.18f, fillPaint)
        strokePaint.color = 0xFFB08D57.toInt()
        strokePaint.strokeWidth = r * 0.09f
        canvas.drawLine(-r * 0.26f, -r * 0.50f, r * 0.26f, -r * 0.50f, strokePaint)
        // outline
        strokePaint.color = 0xFFB08D57.toInt()
        strokePaint.strokeWidth = r * 0.07f
        canvas.drawRoundRect(rect, r * 0.28f, r * 0.28f, strokePaint)
        canvas.restore()
    }

    /**
     * Forgiving hit test: a circle a little larger than the ingredient.
     */
    fun hit(x: Float, y: Float, cx: Float, cy: Float, r: Float): Boolean =
        hypot(x - cx, y - cy) <= r * 1.6f

    companion object {
        const val COUNT = 12

        const val TOMATO = 0
        const val EGG = 1
        const val SCALLION = 2
        const val CARROT = 3
        const val POTATO = 4
        const val GREENS = 5
        const val APPLE = 6
        const val BANANA = 7
        const val STRAWBERRY = 8
        const val NOODLES = 9
        const val FLOUR = 10   // hand-drawn sack
        const val SUGAR = 11   // hand-drawn sack

        /** Per-ingredient voice line pair (add prompt, add praise). */
        fun addVoice(ingredient: Int): Pair<Int, Int> = when (ingredient) {
            TOMATO -> R.raw.add_tomato to R.raw.ok_tomato
            EGG -> R.raw.add_egg to R.raw.ok_egg
            SCALLION -> R.raw.add_scallion to R.raw.ok_scallion
            CARROT -> R.raw.add_carrot to R.raw.ok_carrot
            POTATO -> R.raw.add_potato to R.raw.ok_potato
            GREENS -> R.raw.add_greens to R.raw.ok_greens
            APPLE -> R.raw.add_apple to R.raw.ok_apple
            BANANA -> R.raw.add_banana to R.raw.ok_banana
            STRAWBERRY -> R.raw.add_strawberry to R.raw.ok_strawberry
            NOODLES -> R.raw.add_noodles to R.raw.ok_noodles
            FLOUR -> R.raw.add_flour to R.raw.ok_flour
            else -> R.raw.add_sugar to R.raw.ok_sugar
        }

        /** Per-ingredient cut instruction voice line. */
        fun cutVoice(ingredient: Int, tear: Boolean): Int = when {
            tear -> R.raw.tear_greens
            ingredient == TOMATO -> R.raw.cut_tomato
            ingredient == CARROT -> R.raw.cut_carrot
            ingredient == POTATO -> R.raw.cut_potato
            ingredient == APPLE -> R.raw.cut_apple
            ingredient == BANANA -> R.raw.cut_banana
            else -> R.raw.cut_praise
        }
    }
}
