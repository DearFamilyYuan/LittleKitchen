package com.alair.littlekitchen

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.media.AudioAttributes
import android.media.SoundPool
import android.util.Log
import android.view.Choreographer
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * "Little Kitchen" (小厨房做饭): the fixed 7-8 step cook flow for kids 3-5.
 *
 * SELECT -> WASH -> CUT -> [CRACK if eggs] -> ADD -> STIR -> PLATE -> SERVE
 * and exactly two dishes per session before the goodbye screen - nothing
 * to configure, no way to fail: a wrong drag only bounces home with a
 * gentle voice line, never a red cross or a buzzer.
 *
 * Design goals (same rules as the sibling projects):
 *  - nothing can "go wrong": no lives, no losing, no fail state
 *  - huge forgiving hit zones; tap fallback under every drag gesture
 *  - every action gives sound + haptics + a visual reaction
 *  - a 10-minute session timer ends play on its own; MainActivity loops
 *    a gentle voice reminder afterwards (screen-time for parents)
 */
class GameView(context: Context) : View(context), Choreographer.FrameCallback {

    // ---------------------------------------------------------------- small anim types

    private class Particle(
        var x: Float, var y: Float, var vx: Float, var vy: Float,
        val size: Float, val color: Int, var life: Float, val maxLife: Float
    )

    private class Ring(
        val x: Float, val y: Float, val r0: Float,
        var life: Float, val maxLife: Float, val color: Int
    )

    private class FloatText(
        val x: Float, var y: Float, var life: Float, val maxLife: Float,
        val text: String, val color: Int
    )

    /** Flying ingredient tween (add-in / plate-in / serve). */
    private class Fly(
        val ingredient: Int, var x: Float, var y: Float,
        val fromX: Float, val fromY: Float,
        val toX: Float, val toY: Float, var t: Float
    )

    private enum class Phase {
        MENU, SELECT, WASH, CUT, CRACK, ADD, STIR, PLATE, SERVE, END
    }

    private val density = resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density

    private val food = FoodRenderer(density)
    private val kit = KitchenRenderer(density)

    private val particles = mutableListOf<Particle>()
    private val rings = mutableListOf<Ring>()
    private val floatTexts = mutableListOf<FloatText>()
    private val flies = mutableListOf<Fly>()

    private val palette = intArrayOf(
        0xFFEF5350.toInt(), 0xFFFF7043.toInt(), 0xFFFFEE58.toInt(),
        0xFF66BB6A.toInt(), 0xFF26C6DA.toInt(), 0xFF42A5F5.toInt(),
        0xFFAB47BC.toInt(), 0xFFEC407A.toInt()
    )

    // ---------------------------------------------------------------- session state
    private var phase = Phase.MENU
    private var dish: Dish.Definition? = null
    private var dishesDone = 0
    private var phaseT = 0f            // seconds in current phase
    private var totalTime = 0f         // active play seconds (10-min timer)

    /** Set by MainActivity when the 10-minute session is over. */
    var isTimeUp = false
    var onTimeUp: (() -> Unit)? = null

    // ---- wash state
    private var washIdx = 0
    private val mudSpots = mutableListOf<Pair<Float, Float>>()  // offsets vs item r
    private var spongeX = 0f
    private var spongeY = 0f
    private var spongeWet = false
    private var faucetRunning = 0f    // >0: seconds left of the tap burst
    private var washWiped = false
    private var washPhaseT = 0f       // seconds since the wash step began
    private var washCleaned = false   // all items clean, waiting for the 15s floor
    private var waterStream = 0       // looping water sound stream id

    // ---- cut state
    private var cutIdx = 0
    private val cutDone = mutableListOf<Boolean>()   // per line of current task
    private var knifeX = 0f
    private var knifeY = 0f
    private var dragging = false
    private var dragMoved = false
    private var downX = 0f
    private var downY = 0f
    private val cutPieces = mutableListOf<Pair<Float, Float>>() // stack positions

    // ---- crack state
    private var cracked = 0
    private var crackAnim = 0f        // >0 while the egg is falling
    private var dragEggIdx = -1       // egg being dragged to the bowl
    private var crackFromX = 0f       // fall origin (release point)
    private var crackFromY = 0f

    // ---- add state
    private var addIdx = 0

    // ---- stir state
    private var stirProgress = 0f     // 0..3 stars
    private var stirAngle = 0f
    private var touchingPot = false

    // ---- plate state
    private var plated = 0
    private var plateAnim = 0f

    // ---- serve state
    private var serveT = 0f           // anim clock for the bite sequence
    private var serveStage = 0        // 0 idle, 1 flying, 2 bite, 3 happy
    private var happyT = 0f

    // ---------------------------------------------------------------- sound

    private val soundPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(6)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()
    private val soundIds = HashMap<Int, Int>()
    private var soundLoaded = false
    private var voiceStream = 0

    /** Every raw resource we may play (effects + voice lines). */
    private val rawList = intArrayOf(
        R.raw.wipe, R.raw.water, R.raw.chop, R.raw.crack, R.raw.sizzle,
        R.raw.stir, R.raw.ding, R.raw.pop, R.raw.done, R.raw.boing, R.raw.cheer,
        R.raw.prompt_select_dish,
        R.raw.select_tomato_egg, R.raw.select_veg_soup, R.raw.select_fruit_salad,
        R.raw.select_cookies, R.raw.select_noodles,
        R.raw.wash_start, R.raw.wash_rub, R.raw.wash_retry, R.raw.wash_done,
        R.raw.cut_tomato, R.raw.cut_carrot, R.raw.cut_potato, R.raw.cut_apple,
        R.raw.cut_banana, R.raw.tear_greens, R.raw.cut_praise, R.raw.cut_done,
        R.raw.egg_start, R.raw.egg_hit, R.raw.egg_done,
        R.raw.add_tomato, R.raw.add_egg, R.raw.add_scallion, R.raw.add_carrot,
        R.raw.add_potato, R.raw.add_greens, R.raw.add_apple, R.raw.add_banana,
        R.raw.add_strawberry, R.raw.add_flour, R.raw.add_sugar, R.raw.add_noodles,
        R.raw.add_retry, R.raw.add_done,
        R.raw.ok_tomato, R.raw.ok_egg, R.raw.ok_scallion, R.raw.ok_carrot,
        R.raw.ok_potato, R.raw.ok_greens, R.raw.ok_apple, R.raw.ok_banana,
        R.raw.ok_strawberry, R.raw.ok_flour, R.raw.ok_sugar, R.raw.ok_noodles,
        R.raw.stir_fry, R.raw.stir_soup, R.raw.stir_mix, R.raw.stir_knead,
        R.raw.stir_boil, R.raw.stir_done,
        R.raw.plate_start, R.raw.plate_done,
        R.raw.serve_start, R.raw.serve_eat, R.raw.serve_again,
        R.raw.session_end
    )

    init {
        soundPool.setOnLoadCompleteListener { _, _, _ ->
            // count loads; consider ready once the majority is in
            loadedCount++
            if (loadedCount >= rawList.size / 2) soundLoaded = true
        }
        for (res in rawList) soundIds[res] = soundPool.load(context, res, 1)
    }

    private var loadedCount = 0

    // ---------------------------------------------------------------- lifecycle

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        running = true
        lastFrame = 0
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun onDetachedFromWindow() {
        running = false
        Choreographer.getInstance().removeFrameCallback(this)
        soundPool.release()
        super.onDetachedFromWindow()
    }

    private var running = false
    private var lastFrame = 0L

    fun onPauseGame() {
        touchingPot = false
        dragging = false
    }

    fun onResumeGame() {
        lastFrame = 0
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        if (lastFrame != 0L) {
            val dt = ((frameTimeNanos - lastFrame) / 1_000_000_000.0).toFloat()
                .coerceIn(0f, 0.05f)
            update(dt)
            invalidate()
        }
        lastFrame = frameTimeNanos
        Choreographer.getInstance().postFrameCallback(this)
    }

    // ---------------------------------------------------------------- update

    private fun update(dt: Float) {
        phaseT += dt
        if (waterStream != 0 && (phase != Phase.WASH || isTimeUp)) stopWaterLoop()
        if (!isTimeUp && phase != Phase.MENU) {
            totalTime += dt
            if (totalTime >= SESSION_SECONDS) {
                isTimeUp = true
                onTimeUp?.invoke()
                performHaptic()
            }
        }

        // particles / rings / float texts
        val pit = particles.iterator()
        while (pit.hasNext()) {
            val p = pit.next()
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.vy += dp(600f) * dt
            p.life -= dt
            if (p.life <= 0f) pit.remove()
        }
        val rit = rings.iterator()
        while (rit.hasNext()) {
            val r = rit.next()
            r.life -= dt
            if (r.life <= 0f) rit.remove()
        }
        val fit = floatTexts.iterator()
        while (fit.hasNext()) {
            val f = fit.next()
            f.y -= dp(40f) * dt
            f.life -= dt
            if (f.life <= 0f) fit.remove()
        }

        when (phase) {
            Phase.WASH -> updateWash(dt)
            Phase.CUT -> updateCut(dt)
            Phase.CRACK -> updateCrack(dt)
            Phase.ADD -> updateAdd(dt)
            Phase.STIR -> updateStir(dt)
            Phase.PLATE -> updatePlate(dt)
            Phase.SERVE -> updateServe(dt)
            else -> Unit
        }

        // idle voice nudge
        if (!isTimeUp && phase != Phase.MENU && phase != Phase.END &&
            phase != Phase.SELECT && phaseT > 2f
        ) {
            idleT += dt
            if (idleT > 5f) {
                idleT = 0f
                playVoice(stepPromptVoice())
            }
        }
    }

    private var idleT = 0f

    private fun stepPromptVoice(): Int = when (phase) {
        Phase.WASH -> R.raw.wash_start
        Phase.CUT -> dish?.cut?.getOrNull(cutIdx)?.let {
            FoodRenderer.cutVoice(it.ingredient, it.tear)
        } ?: R.raw.cut_done
        Phase.CRACK -> R.raw.egg_start
        Phase.ADD -> dish?.add?.getOrNull(addIdx)?.let {
            FoodRenderer.addVoice(it).first
        } ?: R.raw.add_done
        Phase.STIR -> stirVoice()
        Phase.PLATE -> R.raw.plate_start
        Phase.SERVE -> R.raw.serve_start
        else -> R.raw.prompt_select_dish
    }

    private fun stirVoice(): Int = when (dish?.stir) {
        Dish.Stir.FRY -> R.raw.stir_fry
        Dish.Stir.SOUP -> R.raw.stir_soup
        Dish.Stir.MIX -> R.raw.stir_mix
        Dish.Stir.KNEAD -> R.raw.stir_knead
        Dish.Stir.BOIL -> R.raw.stir_boil
        else -> R.raw.stir_fry
    }

    // ---------------------------------------------------------------- wash step

    private fun startWashTask() {
        val d = dish ?: return
        val task = d.wash[washIdx]
        mudSpots.clear()
        // deterministic spot ring around the item
        val n = task.spots
        for (i in 0 until n) {
            val a = Math.PI * 2 * i / n + 0.6
            mudSpots.add(
                (cos(a).toFloat() * 0.42f) to (sin(a).toFloat() * 0.34f)
            )
        }
        washWiped = false
    }

    private fun updateWash(dt: Float) {
        // sponge eases toward the finger
        spongeX += (spongeTX - spongeX) * min(1f, dt * 12f)
        spongeY += (spongeTY - spongeY) * min(1f, dt * 12f)
        if (faucetRunning > 0f) faucetRunning -= dt
        washPhaseT += dt
        // the wash step lasts at least 15 s; early finishers wait under the water
        if (washCleaned && washPhaseT >= 15f) advanceWash()
    }

    private fun advanceWash() {
        washCleaned = false
        playSound(R.raw.ding)
        nextPhase(Phase.CUT) { enterCut() }
    }

    private fun startWaterLoop() {
        if (soundLoaded && waterStream == 0) {
            waterStream = soundPool.play(soundIds[R.raw.water] ?: 0, 0.45f, 0.45f, 1, -1, 1f)
        }
    }

    private fun stopWaterLoop() {
        if (waterStream != 0) {
            soundPool.stop(waterStream)
            waterStream = 0
        }
    }

    private var spongeTX = 0f
    private var spongeTY = 0f

    // ---------------------------------------------------------------- cut step

    private fun updateCut(dt: Float) {
        // nothing continuous: cuts are event driven
    }

    private fun cutLines(task: Dish.CutTask): List<Pair<Float, Float>> {
        // list of line x-positions across the item (unit space)
        val res = mutableListOf<Pair<Float, Float>>()
        when {
            task.tear -> res.add(0f to 0f)  // center tear line (encoded below)
            task.piece == Dish.Piece.CHUNKS && task.lines == 2 -> {
                res.add(0f to 0f)      // horizontal
                res.add(1f to 0f)      // vertical (1 marks vertical)
            }
            else -> for (i in 0 until task.lines) {
                val x = -0.45f + 0.9f * (i + 1) / (task.lines + 1)
                res.add(x to 0f)
            }
        }
        return res
    }

    // ---------------------------------------------------------------- crack step

    private fun updateCrack(dt: Float) {
        if (crackAnim > 0f) {
            crackAnim -= dt
            if (crackAnim <= 0f) {
                // egg landed: sparkle in the bowl
                val (bx, by) = crackBowlPos()
                burst(bx, by, 8)
            }
        }
    }

    // ---------------------------------------------------------------- add step

    private fun updateAdd(dt: Float) {
        val it = flies.iterator()
        while (it.hasNext()) {
            val f = it.next()
            f.t += dt * 2.2f
            val e = easeOutBack(f.t.coerceAtMost(1f))
            f.x = f.fromX + (f.toX - f.fromX) * e
            f.y = f.fromY + (f.toY - f.fromY) * e
            if (f.t >= 1f) {
                it.remove()
                onFlyLanded(f)
            }
        }
    }

    private fun onFlyLanded(f: Fly) {
        val d = dish ?: return
        val (px, py) = potPos()
        burst(px, py, 10)
        rings.add(Ring(px, py, potR() * 0.4f, 0.6f, 0.6f, 0xFFFFB74D.toInt()))
        playSound(R.raw.sizzle)
        performHaptic()
        playVoice(FoodRenderer.addVoice(f.ingredient).second)
        addIdx++
        if (addIdx >= d.add.size) {
            playSound(R.raw.ding)
            playVoice(R.raw.add_done)
            burst(px, py, 18)
            // all ingredients in -> stir step shortly
            postDelayed({
                if (phase == Phase.ADD) {
                    nextPhase(Phase.STIR) {
                        stirProgress = 0f
                        stirAngle = 0f
                        playVoice(stirVoice())
                    }
                }
            }, 1200)
        }
        idleT = 0f
    }

    // ---------------------------------------------------------------- stir step

    private fun updateStir(dt: Float) {
        if (touchingPot && !isTimeUp) {
            stirAngle += dt * 6f
            stirProgress += dt * 0.55f        // any sustained touch counts
            if (stirProgress >= 3f) {
                stirProgress = 3f
                touchingPot = false
                playSound(R.raw.done)
                playVoice(R.raw.stir_done)
                val (px, py) = potPos()
                burst(px, py, 22)
                rings.add(Ring(px, py, potR() * 0.9f, 0.8f, 0.8f, 0xFFFFD54F.toInt()))
                performHaptic()
                postDelayed({
                    if (phase == Phase.STIR) {
                        nextPhase(Phase.PLATE) {
                            plated = 0
                            playVoice(R.raw.plate_start)
                        }
                    }
                }, 1300)
            } else if ((stirAngle % 2f) < dt * 6f) {
                playSound(R.raw.stir, vol = 0.7f)
                performHaptic()
            }
        }
    }

    // ---------------------------------------------------------------- plate step

    private fun updatePlate(dt: Float) {
        val it = flies.iterator()
        while (it.hasNext()) {
            val f = it.next()
            f.t += dt * 2.6f
            val e = easeOutBack(f.t.coerceAtMost(1f))
            f.x = f.fromX + (f.toX - f.fromX) * e
            f.y = f.fromY + (f.toY - f.fromY) * e
            if (f.t >= 1f) {
                it.remove()
                plated++
                playSound(R.raw.pop, vol = 0.8f)
                val d = dish ?: return
                if (plated >= d.add.size) {
                    playSound(R.raw.done)
                    playVoice(R.raw.plate_done)
                    val (vx, vy) = vesselPos()
                    burst(vx, vy, 16)
                    performHaptic()
                    postDelayed({
                        if (phase == Phase.PLATE) {
                            nextPhase(Phase.SERVE) {
                                serveStage = 0
                                serveT = 0f
                                dragX = 0f
                                dragY = 0f
                            }
                        }
                    }, 1300)
                }
            }
        }
    }

    // ---------------------------------------------------------------- serve step

    private fun updateServe(dt: Float) {
        if (serveStage == 1) {
            serveT += dt * 1.8f
            if (serveT >= 1f) {
                serveT = 1f
                serveStage = 2
                playSound(R.raw.cheer)
                playVoice(R.raw.serve_eat)
                performHaptic()
                val (px, py) = parentPos()
                burst(px, py, 26)
            }
        } else if (serveStage == 2) {
            serveT += dt
            if (serveT >= 1.8f) {
                serveStage = 3
                happyT = 0f
            }
        } else if (serveStage == 3) {
            happyT += dt
            // second dish celebrated -> the goodbye screen pops itself up
            if (dishesDone >= DISHES_PER_SESSION && happyT > 3f) {
                goEnd()
            }
        }
    }

    // ---------------------------------------------------------------- helpers

    private fun potPos(): Pair<Float, Float> =
        (layoutW / 2f) to (layoutH * 0.34f)

    private fun potR(): Float = min(layoutW, layoutH) * 0.21f

    private fun parentPos(): Pair<Float, Float> =
        (layoutW * 0.72f) to (layoutH * 0.32f)

    private fun vesselPos(): Pair<Float, Float> =
        (layoutW * 0.53f) to (layoutH * 0.45f)

    private fun crackBowlPos(): Pair<Float, Float> =
        (layoutW / 2f) to (layoutH * 0.38f)

    private fun eggSlotPos(i: Int): Pair<Float, Float> {
        val d = dish ?: return 0f to 0f
        val (bx, _) = crackBowlPos()
        return (bx - (d.eggs - 1) * dp(52f) / 2f + i * dp(52f)) to layoutH * 0.74f
    }

    private var layoutW = 0
    private var layoutH = 0

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutW = w
        layoutH = h
        if (spongeX == 0f) {
            spongeX = w / 2f
            spongeY = h * 0.80f
            spongeTX = spongeX
            spongeTY = spongeY
            knifeX = w * 0.82f
            knifeY = h * 0.52f
        }
    }

    private fun easeOutBack(t: Float): Float {
        val c1 = 1.70158f
        val c3 = c1 + 1f
        val u = t - 1f
        return 1f + c3 * u * u * u + c1 * u * u
    }

    private fun burst(x: Float, y: Float, count: Int) {
        for (i in 0 until count) {
            val a = Random.nextFloat() * Math.PI.toFloat() * 2f
            val sp = dp(120f) + Random.nextFloat() * dp(260f)
            particles.add(
                Particle(
                    x, y, cos(a) * sp, sin(a) * sp - dp(160f),
                    dp(5f) + Random.nextFloat() * dp(8f),
                    palette[Random.nextInt(palette.size)],
                    0.7f + Random.nextFloat() * 0.5f, 1.2f
                )
            )
        }
    }

    private fun performHaptic() {
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    private fun playSound(id: Int, vol: Float = 1f, pitch: Float = 1f) {
        if (soundLoaded && soundIds[id] != null) {
            soundPool.play(soundIds[id]!!, vol, vol, 1, 0, pitch)
        }
    }

    /** Speak a voice line, cutting any previous one off. */
    private fun playVoice(id: Int) {
        if (!soundLoaded) return
        if (voiceStream != 0) soundPool.stop(voiceStream)
        voiceStream = soundPool.play(soundIds[id] ?: 0, 1f, 1f, 2, 0, 1f)
        idleT = 0f
    }

    // ---------------------------------------------------------------- input

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (isTimeUp) return true
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                dragMoved = false
                onTouchDown(event.x, event.y)
            }
            MotionEvent.ACTION_MOVE -> {
                if (hypot(event.x - downX, event.y - downY) > dp(12f)) dragMoved = true
                onTouchMove(event.x, event.y)
            }
            MotionEvent.ACTION_UP -> {
                onTouchUp(event.x, event.y)
                dragging = false
                touchingPot = false
            }
            MotionEvent.ACTION_CANCEL -> {
                dragging = false
                touchingPot = false
                dragEggIdx = -1
                if (phase == Phase.WASH) {
                    spongeTX = layoutW / 2f
                    spongeTY = layoutH * 0.80f
                }
            }
        }
        idleT = 0f
        return true
    }

    private fun onTouchDown(x: Float, y: Float) {
        when (phase) {
            Phase.MENU -> {
                if (menuButtonHit(x, y)) {
                    playSound(R.raw.ding)
                    performHaptic()
                    goSelect()
                }
            }
            Phase.SELECT -> {
                val idx = selectCardHit(x, y)
                if (idx >= 0) pickDish(idx)
            }
            Phase.WASH -> {
                // faucet toggle
                val (fx, fy) = faucetPos()
                if (hypot(x - fx, y - fy) < dp(60f)) {
                    faucetRunning = 3f
                    playSound(R.raw.water)
                    performHaptic()
                    return
                }
                // sponge grab or direct spot tap
                val (ix, iy) = washItemPos()
                val ir = washItemR()
                if (hypot(x - spongeX, y - spongeY) < dp(70f)) {
                    spongeWet = true
                    dragging = true
                    spongeTX = x
                    spongeTY = y
                    return
                }
                // tap fallback: tap the veggie -> wipe one spot
                if (hypot(x - ix, y - iy) < ir * 1.8f && mudSpots.isNotEmpty()) {
                    mudSpots.removeAt(mudSpots.lastIndex)
                    playSound(R.raw.wipe)
                    playVoice(R.raw.wash_rub)
                    performHaptic()
                    checkWashDone()
                }
            }
            Phase.CUT -> {
                // tap fallback: tap near a line cuts it
                val lineIdx = cutLineHit(x, y)
                if (lineIdx >= 0) doCut(lineIdx, x, y)
                else {
                    dragging = true
                    knifeX = x
                    knifeY = y
                }
            }
            Phase.CRACK -> {
                if (crackAnim <= 0f && cracked < (dish?.eggs ?: 0)) {
                    // grab an egg to carry it to the bowl (drag-only)
                    for (i in cracked until (dish?.eggs ?: 0)) {
                        val (ex, ey) = eggSlotPos(i)
                        if (hypot(x - ex, y - ey) < dp(52f)) {
                            dragging = true
                            dragEggIdx = i
                            dragX = x
                            dragY = y
                            break
                        }
                    }
                }
            }
            Phase.ADD -> {
                val idx = addIconHit(x, y)
                if (idx >= 0) {
                    dragging = true
                    dragIngredient = idx
                    dragX = x
                    dragY = y
                }
            }
            Phase.STIR -> {
                val (px, py) = potPos()
                if (hypot(x - px, y - py) < potR() * 2f) {
                    touchingPot = true
                    playSound(R.raw.stir, vol = 0.6f)
                }
            }
            Phase.PLATE -> {
                if (plated < (dish?.add?.size ?: 0) && flies.isEmpty()) {
                    // tap pot (or anywhere) starts the next item flying in
                    val (px, py) = potPos()
                    if (hypot(x - px, y - py) < potR() * 2.2f || true) {
                        startPlateFly()
                    }
                }
            }
            Phase.SERVE -> {
                if (serveStage == 0) {
                    // grab the plate to carry it to the parent's mouth
                    val (fx, fy) = servePlatePos()
                    if (hypot(x - fx, y - fy) < dp(110f)) {
                        dragging = true
                        dragX = x
                        dragY = y
                    }
                } else if (serveStage == 3 && dishesDone < DISHES_PER_SESSION) {
                    if (nextButtonHit(x, y)) {
                        playSound(R.raw.ding)
                        performHaptic()
                        goSelect()
                    } else if (feedButtonHit(x, y)) {
                        // one more bite: replay the eat moment
                        serveStage = 1
                        serveT = 0f
                        playVoice(R.raw.serve_again)
                        performHaptic()
                    }
                }
            }
            Phase.END -> {
                if (menuButtonHit(x, y)) {
                    playSound(R.raw.ding)
                    performHaptic()
                    resetSession()
                    goMenu()
                }
            }
            else -> Unit
        }
    }

    private var dragIngredient = -1
    private var dragX = 0f
    private var dragY = 0f

    private fun onTouchMove(x: Float, y: Float) {
        when (phase) {
            Phase.WASH -> {
                if (dragging) {
                    spongeTX = x
                    spongeTY = y
                    // wipe nearby spots (2x forgiving radius)
                    val (ix, iy) = washItemPos()
                    val ir = washItemR()
                    val it = mudSpots.iterator()
                    var wipedAny = false
                    while (it.hasNext()) {
                        val (ox, oy) = it.next()
                        val sx = ix + ox * ir
                        val sy = iy + oy * ir
                        if (hypot(x - sx, y - sy) < ir * 0.75f) {
                            it.remove()
                            wipedAny = true
                            playSound(R.raw.wipe, vol = 0.7f)
                            burst(sx, sy, 4)
                        }
                    }
                    if (wipedAny) {
                        washWiped = true
                        performHaptic()
                        checkWashDone()
                    }
                }
            }
            Phase.CUT -> {
                if (dragging) {
                    knifeX = x
                    knifeY = y
                    // crossing a cut line counts
                    val task = dish?.cut?.getOrNull(cutIdx) ?: return
                    val lines = cutLines(task)
                    for (i in lines.indices) {
                        if (cutDone[i]) continue
                        if (cutLineNear(task, lines[i], x, y)) doCut(i, x, y)
                    }
                }
            }
            Phase.CRACK -> {
                if (dragging && dragEggIdx >= 0) {
                    dragX = x
                    dragY = y
                    // reaching the bowl cracks the egg right away (no need to lift)
                    val (bx, by) = crackBowlPos()
                    if (hypot(x - bx, y - by) < dp(130f)) {
                        crackEgg(x, y)
                        dragEggIdx = -1
                        dragging = false
                    }
                }
            }
            Phase.ADD -> {
                if (dragging) {
                    dragX = x
                    dragY = y
                    // reaching the pot drops the ingredient right away
                    val (px, py) = potPos()
                    if (dragIngredient == addIdx &&
                        hypot(x - px, y - py) < potR() * 2.6f) {
                        dropIngredient()
                    }
                }
            }
            Phase.SERVE -> {
                if (dragging && serveStage == 0) {
                    dragX = x
                    dragY = y
                    // reaching the parent's mouth serves right away
                    val (px, py) = parentPos()
                    val pr = min(layoutW, layoutH) * 0.14f
                    if (hypot(x - px, y - py) < pr * 2.2f) {
                        deliverPlate()
                    }
                }
            }
            else -> Unit
        }
    }

    private fun onTouchUp(x: Float, y: Float) {
        when (phase) {
            Phase.WASH -> {
                if (dragging) {
                    spongeTX = layoutW / 2f
                    spongeTY = layoutH * 0.80f
                    if (!washWiped) playVoice(R.raw.wash_retry)
                }
            }
            Phase.CUT -> {
                if (dragging && !dragMoved) {
                    // plain tap elsewhere: cut the next line automatically
                    val task = dish?.cut?.getOrNull(cutIdx) ?: return
                    for (i in cutDone.indices) {
                        if (!cutDone[i]) {
                            doCut(i, x, y)
                            break
                        }
                    }
                }
            }
            Phase.CRACK -> {
                if (dragging && dragEggIdx >= 0) {
                    val (bx, by) = crackBowlPos()
                    // drag-only: the egg must be carried to the bowl;
                    // a plain tap does nothing (bounces home with a gentle voice)
                    val ok = dragMoved && hypot(x - bx, y - by) < dp(130f)
                    if (ok) {
                        crackEgg(x, y)
                    } else {
                        playSound(R.raw.boing, vol = 0.6f)
                        playVoice(R.raw.add_retry)
                    }
                    dragEggIdx = -1
                }
            }
            Phase.ADD -> {
                if (dragging) {
                    val d = dish ?: return
                    val (px, py) = potPos()
                    // drag-only: the ingredient must be carried to the pot;
                    // a plain tap does nothing (bounces home with a gentle voice)
                    val ok = dragIngredient == addIdx && dragMoved &&
                        hypot(x - px, y - py) < potR() * 2.6f
                    if (ok) {
                        dropIngredient()
                    } else {
                        // bounce home, gentle voice, no penalty
                        playSound(R.raw.boing, vol = 0.6f)
                        playVoice(R.raw.add_retry)
                    }
                    dragIngredient = -1
                }
            }
            Phase.SERVE -> {
                if (dragging && serveStage == 0) {
                    val (px, py) = parentPos()
                    val pr = min(layoutW, layoutH) * 0.14f
                    // release near the parent's mouth to serve
                    if (hypot(x - px, y - py) < pr * 2.2f) {
                        deliverPlate()
                    } else {
                        // bounce home, gentle voice, no penalty
                        dragX = 0f
                        dragY = 0f
                        playSound(R.raw.boing, vol = 0.6f)
                        playVoice(R.raw.add_retry)
                    }
                }
            }
            else -> Unit
        }
    }

    // ---------------------------------------------------------------- wash helpers

    private fun checkWashDone() {
        if (mudSpots.isEmpty()) {
            playSound(R.raw.ding)
            playVoice(R.raw.wash_done)
            val (ix, iy) = washItemPos()
            burst(ix, iy, 14)
            rings.add(Ring(ix, iy, washItemR(), 0.7f, 0.7f, 0xFF4FC3F7.toInt()))
            performHaptic()
            washIdx++
            val d = dish ?: return
            if (washIdx >= d.wash.size) {
                // hold the step until the 15 s floor is reached
                if (washPhaseT >= 15f) advanceWash() else washCleaned = true
            } else {
                startWashTask()
            }
        }
    }

    private fun washItemPos(): Pair<Float, Float> =
        (layoutW / 2f) to (layoutH * 0.32f)

    private fun washItemR(): Float = min(layoutW, layoutH) * 0.16f

    private fun faucetPos(): Pair<Float, Float> =
        (layoutW * 0.16f) to (layoutH * 0.10f)

    // ---------------------------------------------------------------- cut helpers

    private fun enterCut() {
        cutIdx = 0
        cutPieces.clear()
        enterCutTask()
    }

    private fun enterCutTask() {
        val d = dish ?: return
        if (cutIdx >= d.cut.size) {
            playSound(R.raw.ding)
            playVoice(R.raw.cut_done)
            nextPhase(if ((d.eggs) > 0) Phase.CRACK else Phase.ADD) {
                if (d.eggs > 0) enterCrack() else enterAdd()
            }
            return
        }
        val task = d.cut[cutIdx]
        cutDone.clear()
        for (i in cutLines(task).indices) cutDone.add(false)
        playVoice(FoodRenderer.cutVoice(task.ingredient, task.tear))
    }

    private fun doCut(lineIdx: Int, x: Float, y: Float) {
        if (cutDone.getOrNull(lineIdx) == true) return
        cutDone[lineIdx] = true
        playSound(R.raw.chop)
        performHaptic()
        burst(x, y, 6)
        val task = dish?.cut?.getOrNull(cutIdx) ?: return
        if (cutDone.all { it }) {
            playSound(R.raw.ding)
            playVoice(R.raw.cut_praise)
            val (bx, by) = boardPos()
            burst(bx, by, 12)
            cutPieces.add((cutPieces.size * dp(26f)) to 0f)
            cutIdx++
            enterCutTask()
        }
    }

    private fun boardPos(): Pair<Float, Float> =
        (layoutW / 2f) to (layoutH * 0.30f)

    /** Cut line endpoints in screen space for the current task. */
    private fun cutLineScreen(task: Dish.CutTask, line: Pair<Float, Float>): FloatArray {
        val (cx, cy) = boardPos()
        val r = washItemR()
        return if (task.tear || (task.piece == Dish.Piece.CHUNKS && line.first == 1f)) {
            // vertical line down the middle
            floatArrayOf(cx, cy - r * 1.1f, cx, cy + r * 1.1f)
        } else if (task.piece == Dish.Piece.CHUNKS) {
            floatArrayOf(cx - r * 1.1f, cy, cx + r * 1.1f, cy)
        } else {
            val lx = cx + line.first * r * 1.6f
            floatArrayOf(lx, cy - r * 1.1f, lx, cy + r * 1.1f)
        }
    }

    private fun cutLineHit(x: Float, y: Float): Int {
        val task = dish?.cut?.getOrNull(cutIdx) ?: return -1
        val lines = cutLines(task)
        for (i in lines.indices) {
            if (cutDone[i]) continue
            if (cutLineNear(task, lines[i], x, y)) return i
        }
        return -1
    }

    private fun cutLineNear(task: Dish.CutTask, line: Pair<Float, Float>,
                            x: Float, y: Float): Boolean {
        val s = cutLineScreen(task, line)
        return distToSegment(x, y, s[0], s[1], s[2], s[3]) < dp(56f)
    }

    private fun distToSegment(px: Float, py: Float,
                              x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val dx = x2 - x1
        val dy = y2 - y1
        val len2 = dx * dx + dy * dy
        if (len2 == 0f) return hypot(px - x1, py - y1)
        var t = ((px - x1) * dx + (py - y1) * dy) / len2
        t = t.coerceIn(0f, 1f)
        return hypot(px - (x1 + t * dx), py - (y1 + t * dy))
    }

    // ---------------------------------------------------------------- crack / add helpers

    private fun enterCrack() {
        cracked = 0
        crackAnim = 0f
        dragEggIdx = -1
        playVoice(R.raw.egg_start)
    }

    /** The dragged ingredient lands in the pot (arrival on move or on release). */
    private fun dropIngredient() {
        val d = dish ?: return
        if (dragIngredient < 0) return
        val (px, py) = potPos()
        val (fx, fy) = addIconPos(dragIngredient)
        flies.add(Fly(d.add[dragIngredient], fx, fy, fx, fy, px, py, 0f))
        playSound(R.raw.pop)
        dragIngredient = -1
        dragging = false
    }

    /** The plate reaches the parent's mouth (arrival on move or on release). */
    private fun deliverPlate() {
        serveStage = 1
        serveT = 0f
        dishesDone++
        playSound(R.raw.pop)
        playVoice(R.raw.serve_start)
        performHaptic()
        dragging = false
    }

    private fun crackEgg(fromX: Float, fromY: Float) {
        cracked++
        crackAnim = 0.5f
        crackFromX = fromX
        crackFromY = fromY
        playSound(R.raw.crack)
        playVoice(R.raw.egg_hit)
        performHaptic()
        if (cracked >= (dish?.eggs ?: 0)) {
            playSound(R.raw.ding)
            playVoice(R.raw.egg_done)
            postDelayed({
                if (phase == Phase.CRACK) {
                    nextPhase(Phase.ADD) { enterAdd() }
                }
            }, 1200)
        }
    }

    private fun enterAdd() {
        addIdx = 0
        val d = dish ?: return
        playVoice(FoodRenderer.addVoice(d.add[0]).first)
    }

    private fun addIconPos(idx: Int): Pair<Float, Float> {
        val d = dish ?: return (0f to 0f)
        val n = d.add.size
        val spacing = layoutW / (n + 1f)
        return (spacing * (idx + 1)) to (layoutH * 0.78f)
    }

    private fun addIconR(): Float = min(layoutW, layoutH) * 0.10f

    private fun addIconHit(x: Float, y: Float): Int {
        val d = dish ?: return -1
        for (i in d.add.indices) {
            val (ix, iy) = addIconPos(i)
            if (hypot(x - ix, y - iy) < addIconR() * 1.8f) return i
        }
        return -1
    }

    // ---------------------------------------------------------------- plate helpers

    private fun startPlateFly() {
        val d = dish ?: return
        val (px, py) = potPos()
        val (vx, vy) = vesselPos()
        val ing = d.add[plated % d.add.size]
        flies.add(Fly(ing, px, py, px, py, vx, vy, 0f))
        playSound(R.raw.pop, vol = 0.7f)
    }

    // ---------------------------------------------------------------- phase transitions

    private fun nextPhase(p: Phase, after: () -> Unit) {
        phase = p
        phaseT = 0f
        after()
    }

    private fun goMenu() {
        phase = Phase.MENU
        phaseT = 0f
    }

    private fun goSelect() {
        dish = null
        phase = Phase.SELECT
        phaseT = 0f
        playVoice(R.raw.prompt_select_dish)
    }

    private fun pickDish(idx: Int) {
        val d = Dish.all[idx]
        dish = d
        playSound(R.raw.ding)
        performHaptic()
        playVoice(d.selectVoice)
        val (cx, cy) = selectCardPos(idx)
        burst(cx, cy, 14)
        // enter the flow shortly after the card reaction
        postDelayed({
            if (phase == Phase.SELECT && dish === d) {
                if (d.wash.isNotEmpty()) {
                    nextPhase(Phase.WASH) {
                        washIdx = 0
                        washPhaseT = 0f
                        washCleaned = false
                        startWashTask()
                        startWaterLoop()
                        playVoice(R.raw.wash_start)
                    }
                } else if (d.cut.isNotEmpty()) {
                    nextPhase(Phase.CUT) { enterCut() }
                } else if (d.eggs > 0) {
                    nextPhase(Phase.CRACK) { enterCrack() }
                } else {
                    nextPhase(Phase.ADD) { enterAdd() }
                }
            }
        }, 1400)
    }

    private fun goEnd() {
        phase = Phase.END
        phaseT = 0f
        dishesDone = 0
        playSound(R.raw.cheer)
        playVoice(R.raw.session_end)
        burst(layoutW / 2f, layoutH * 0.4f, 30)
    }

    private fun resetSession() {
        dishesDone = 0
        totalTime = 0f
    }

    // ---------------------------------------------------------------- hit zones

    private fun menuButtonHit(x: Float, y: Float): Boolean {
        val (bx, by, bw, bh) = menuButtonRect()
        return x >= bx && x <= bx + bw && y >= by && y <= by + bh
    }

    private fun menuButtonRect(): FloatArray {
        val w = layoutW * 0.62f
        val h = dp(96f)
        return floatArrayOf((layoutW - w) / 2f, layoutH * 0.58f, w, h)
    }

    private fun selectCardPos(idx: Int): Pair<Float, Float> {
        // 15 dishes in a 3 x 5 grid
        val col = idx % 3
        val row = idx / 3
        return (layoutW * (0.20f + 0.30f * col)) to
            (layoutH * (0.235f + 0.163f * row))
    }

    private fun selectCardR(): Float = layoutW * 0.10f

    private fun selectCardHit(x: Float, y: Float): Int {
        for (i in Dish.all.indices) {
            val (cx, cy) = selectCardPos(i)
            if (hypot(x - cx, y - cy) < selectCardR() * 1.5f) return i
        }
        return -1
    }

    /** Resting / dragged position of the plate in the serve step. */
    private fun servePlatePos(): Pair<Float, Float> =
        if (dragX != 0f) dragX to dragY
        else layoutW * 0.32f to layoutH * 0.48f

    private fun nextButtonHit(x: Float, y: Float): Boolean {
        val r = nextButtonRect()
        return x >= r[0] && x <= r[0] + r[2] && y >= r[1] && y <= r[1] + r[3]
    }

    private fun nextButtonRect(): FloatArray {
        val w = layoutW * 0.50f
        val h = dp(88f)
        return floatArrayOf((layoutW - w) / 2f, layoutH * 0.72f, w, h)
    }

    private fun feedButtonHit(x: Float, y: Float): Boolean {
        val r = feedButtonRect()
        return x >= r[0] && x <= r[0] + r[2] && y >= r[1] && y <= r[1] + r[3]
    }

    private fun feedButtonRect(): FloatArray {
        val w = layoutW * 0.50f
        val h = dp(72f)
        return floatArrayOf((layoutW - w) / 2f, layoutH * 0.84f, w, h)
    }

    // ================================================================== DRAW

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        drawBackground(canvas)
        when (phase) {
            Phase.MENU -> drawMenu(canvas)
            Phase.SELECT -> drawSelect(canvas)
            Phase.WASH -> drawWash(canvas)
            Phase.CUT -> drawCut(canvas)
            Phase.CRACK -> drawCrack(canvas)
            Phase.ADD -> drawAdd(canvas)
            Phase.STIR -> drawStir(canvas)
            Phase.PLATE -> drawPlateStep(canvas)
            Phase.SERVE -> drawServe(canvas)
            Phase.END -> drawEnd(canvas)
        }
        drawParticles(canvas)
        drawFloatTexts(canvas)
        drawTimerChip(canvas)
        if (isTimeUp) drawTimeUp(canvas)
    }

    private fun drawBackground(canvas: Canvas) {
        val shader = LinearGradient(
            0f, 0f, 0f, layoutH.toFloat(),
            0xFFFFE8C8.toInt(), 0xFFFFF7EC.toInt(), Shader.TileMode.CLAMP
        )
        val p = Paint()
        p.shader = shader
        canvas.drawRect(0f, 0f, layoutW.toFloat(), layoutH.toFloat(), p)
        // soft idle dots
        p.shader = null
        p.color = 0x14E65100
        for (i in 0 until 6) {
            val x = layoutW * (0.10f + 0.17f * i)
            val y = layoutH * (0.12f + 0.11f * ((i * 37) % 7))
            canvas.drawCircle(x, y, dp(10f + (i % 3) * 6f), p)
        }
    }

    private fun drawMenu(canvas: Canvas) {
        // title
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.textAlign = Paint.Align.CENTER
        p.color = 0xFFE65100.toInt()
        p.textSize = dp(58f)
        p.isFakeBoldText = true
        canvas.drawText(context.getString(R.string.menu_title),
            layoutW / 2f, layoutH * 0.26f, p)
        // pot icon
        kit.drawPot(canvas, layoutW / 2f, layoutH * 0.42f, min(layoutW, layoutH) * 0.13f)
        kit.drawSteam(canvas, layoutW / 2f, layoutH * 0.34f,
            min(layoutW, layoutH) * 0.07f, phaseT)
        // breathing button
        val r = menuButtonRect()
        val breathe = 1f + 0.03f * sin(phaseT * 2.4f)
        canvas.save()
        canvas.translate(r[0] + r[2] / 2f, r[1] + r[3] / 2f)
        canvas.scale(breathe, breathe)
        p.color = 0xFFFF7043.toInt()
        canvas.drawRoundRect(
            RectF(-r[2] / 2f, -r[3] / 2f, r[2] / 2f, r[3] / 2f),
            dp(40f), dp(40f), p
        )
        // big icon (no text): a cloche/dish "start cooking" glyph
        p.color = Color.WHITE
        p.textAlign = Paint.Align.CENTER
        p.textSize = dp(56f)
        canvas.drawText("\uD83C\uDF73", 0f, dp(20f), p)   // cooked-food icon
        canvas.restore()
    }

    private fun drawSelect(canvas: Canvas) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.textAlign = Paint.Align.CENTER
        p.color = 0xFFE65100.toInt()
        p.textSize = dp(38f)
        p.isFakeBoldText = true
        canvas.drawText(context.getString(R.string.step_select),
            layoutW / 2f, layoutH * 0.12f, p)
        for (i in Dish.all.indices) {
            val d = Dish.all[i]
            val (cx, cy) = selectCardPos(i)
            val r = selectCardR()
            // card
            p.color = 0xFFFFFFFF.toInt()
            canvas.drawRoundRect(
                RectF(cx - r, cy - r * 1.15f, cx + r, cy + r * 1.15f),
                dp(24f), dp(24f), p
            )
            p.color = 0x22000000
            p.style = Paint.Style.STROKE
            p.strokeWidth = dp(3f)
            canvas.drawRoundRect(
                RectF(cx - r, cy - r * 1.15f, cx + r, cy + r * 1.15f),
                dp(24f), dp(24f), p
            )
            p.style = Paint.Style.FILL
            // ingredient mini icons
            val mini = r * 0.34f
            val add = d.add
            val shown = min(add.size, 3)
            for (k in 0 until shown) {
                food.draw(canvas, add[k],
                    cx + (k - (shown - 1) / 2f) * mini * 1.25f,
                    cy - r * 0.18f, mini)
            }
            // name (shrink to fit the card)
            p.color = 0xFF5D4037.toInt()
            val name = context.getString(d.nameRes)
            p.textSize = dp(17f)
            p.isFakeBoldText = true
            val maxW = r * 1.9f
            val tw = p.measureText(name)
            if (tw > maxW) p.textSize *= maxW / tw
            canvas.drawText(name, cx, cy + r * 0.82f, p)
        }
    }

    private fun drawWash(canvas: Canvas) {
        val (ix, iy) = washItemPos()
        val ir = washItemR()
        val sinkTop = layoutH * 0.16f
        val sinkBottom = layoutH * 0.52f
        kit.drawSink(canvas, layoutW * 0.06f, sinkTop, layoutW * 0.94f, sinkBottom)
        kit.drawFaucet(canvas, layoutW * 0.16f, sinkTop - dp(8f), dp(46f),
            running = true, waterT = phaseT)
        // ingredient with mud spots
        val d = dish ?: return
        if (washIdx < d.wash.size) {
            food.draw(canvas, d.wash[washIdx].ingredient, ix, iy, ir)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.color = 0xFF795548.toInt()
            for ((ox, oy) in mudSpots) {
                canvas.drawCircle(ix + ox * ir, iy + oy * ir, ir * 0.17f, paint)
            }
            // clean and waiting for the step floor: gentle sparkle ring
            if (washCleaned) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = dp(5f)
                paint.color = 0x884FC3F7.toInt()
                canvas.drawCircle(ix, iy,
                    ir * (1.1f + 0.1f * sin(phaseT * 3f)), paint)
            }
        }
        // progress drops
        if (washIdx < d.wash.size) {
            val total = d.wash[washIdx].spots.coerceAtLeast(1)
            for (i in 0 until total) {
                val filled = mudSpots.size <= total - 1 - i
                kit.drawDrop(canvas, ix - (total - 1) * dp(16f) / 2f + i * dp(16f),
                    iy + ir * 1.45f, dp(9f), filled)
            }
        }
        // sponge
        kit.drawSponge(canvas, spongeX, spongeY, dp(44f), wet = spongeWet)
    }

    private fun drawCut(canvas: Canvas) {
        val d = dish ?: return
        if (cutIdx >= d.cut.size) return
        val task = d.cut[cutIdx]
        val (cx, cy) = boardPos()
        val r = washItemR()
        kit.drawBoard(canvas, cx, cy + r * 0.35f, layoutW * 0.78f, r * 2.0f)
        food.draw(canvas, task.ingredient, cx, cy, r)
        // cut lines (dashed) + arrows
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.style = Paint.Style.STROKE
        p.strokeWidth = dp(6f)
        p.pathEffect = DashPathEffect(floatArrayOf(dp(18f), dp(14f)), 0f)
        val lines = cutLines(task)
        for (i in lines.indices) {
            val s = cutLineScreen(task, lines[i])
            p.color = if (cutDone[i]) 0x44FFFFFF else 0xCCFF7043.toInt()
            canvas.drawLine(s[0], s[1], s[2], s[3], p)
            // down arrow
            if (!cutDone[i]) {
                p.pathEffect = null
                p.color = 0xCCFF7043.toInt()
                val mx = (s[0] + s[2]) / 2f
                val my = (s[1] + s[3]) / 2f
                canvas.drawLine(mx, my - dp(30f), mx, my + dp(18f), p)
                canvas.drawLine(mx - dp(14f), my + dp(2f), mx, my + dp(18f), p)
                canvas.drawLine(mx + dp(14f), my + dp(2f), mx, my + dp(18f), p)
                p.pathEffect = DashPathEffect(floatArrayOf(dp(18f), dp(14f)), 0f)
            }
        }
        p.pathEffect = null
        // cut pieces stack
        for (i in cutPieces.indices) {
            food.draw(canvas, task.ingredient,
                cx - cutPieces.size * dp(16f) + i * dp(32f) + dp(16f),
                layoutH * 0.68f, r * 0.42f)
        }
        // knife
        kit.drawKnife(canvas, knifeX, knifeY, dp(52f))
        // progress stars
        for (i in lines.indices) {
            kit.drawStar(canvas, cx - (lines.size - 1) * dp(22f) / 2f + i * dp(22f),
                cy - r * 1.6f, dp(11f),
                if (cutDone[i]) 0xFFFFD54F.toInt() else 0x33FFD54F)
        }
    }

    private fun drawCrack(canvas: Canvas) {
        val d = dish ?: return
        val (bx, by) = crackBowlPos()
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        // bowl target: pulsing ring + dashed guide (drag the egg here)
        if (crackAnim <= 0f && dragEggIdx < 0 && cracked < d.eggs) {
            val pulse = 1f + 0.12f * sin(phaseT * 3.5f)
            p.style = Paint.Style.STROKE
            p.strokeWidth = dp(6f)
            p.color = 0x88FFB74D.toInt()
            canvas.drawCircle(bx, by, dp(110f) * pulse, p)
            p.pathEffect = DashPathEffect(floatArrayOf(dp(16f), dp(14f)), 0f)
            p.color = 0x66FF7043.toInt()
            val (ex, ey) = eggSlotPos(cracked)
            canvas.drawLine(ex, ey, bx, by, p)
            p.pathEffect = null
            p.style = Paint.Style.FILL
        }
        kit.drawGlassBowl(canvas, bx, by, dp(110f))
        // eggs waiting below
        p.textAlign = Paint.Align.CENTER
        for (i in cracked until d.eggs) {
            if (dragging && i == dragEggIdx) continue  // drawn on top later
            val (ex, ey) = eggSlotPos(i)
            food.draw(canvas, FoodRenderer.EGG, ex, ey, dp(38f))
        }
        // falling egg anim (from the release point into the bowl)
        if (crackAnim > 0f) {
            val t = 1f - crackAnim / 0.5f
            food.draw(canvas, FoodRenderer.EGG,
                crackFromX + (bx - crackFromX) * t,
                crackFromY + (by - crackFromY) * t, dp(38f))
        }
        // already-cracked yolks in the bowl
        p.color = 0xFFFFCC80.toInt()
        for (i in 0 until cracked) {
            canvas.drawCircle(bx - dp(18f) + i * dp(20f), by + dp(6f), dp(16f), p)
        }
        // dragged egg follows the finger
        if (dragging && dragEggIdx >= 0) {
            food.draw(canvas, FoodRenderer.EGG, dragX, dragY, dp(44f))
        }
    }

    private fun drawAdd(canvas: Canvas) {
        val d = dish ?: return
        val (px, py) = potPos()
        val r = potR()
        kit.drawPot(canvas, px, py, r)
        // ingredients already in the pot
        for (i in 0 until addIdx.coerceAtMost(d.add.size)) {
            val a = Math.PI * 2 * i / d.add.size
            food.draw(canvas, d.add[i],
                px + cos(a).toFloat() * r * 0.30f,
                kit.potFoodCy(py, r) + sin(a).toFloat() * r * 0.12f,
                r * 0.26f)
        }
        if (addIdx < d.add.size) {
            kit.drawSteam(canvas, px, py - r * 0.9f, r * 0.4f, phaseT)
        }
        // ingredient icons at the bottom
        for (i in d.add.indices) {
            val (ix, iy) = addIconPos(i)
            val target = i == addIdx
            val rr = if (target) addIconR() * 1.15f else addIconR()
            if (dragging && dragIngredient == i && target) continue  // drawn on top later
            val alpha = if (i < addIdx) 60 else if (target) 255 else 120
            canvas.saveLayerAlpha(
                ix - rr * 2f, iy - rr * 2f, ix + rr * 2f, iy + rr * 2f, alpha
            )
            food.draw(canvas, d.add[i], ix, iy, rr)
            canvas.restore()
            if (target) {
                // gentle bounce + arrow to the pot
                val bounce = sin(phaseT * 4f) * dp(6f)
                val p = Paint(Paint.ANTI_ALIAS_FLAG)
                p.color = 0xFFFF7043.toInt()
                p.strokeWidth = dp(6f)
                p.style = Paint.Style.STROKE
                val ay = iy - rr * 1.6f + bounce
                canvas.drawLine(ix, ay, ix, ay - dp(30f), p)
                canvas.drawLine(ix - dp(14f), ay - dp(12f), ix, ay - dp(30f), p)
                canvas.drawLine(ix + dp(14f), ay - dp(12f), ix, ay - dp(30f), p)
            }
        }
        // flying / dragged ingredient
        for (f in flies) food.draw(canvas, f.ingredient, f.x, f.y, addIconR())
        if (dragging && dragIngredient >= 0) {
            food.draw(canvas, d.add[dragIngredient], dragX, dragY, addIconR())
        }
    }

    private fun drawStir(canvas: Canvas) {
        val d = dish ?: return
        val (px, py) = potPos()
        val r = potR() * 1.25f
        kit.drawPot(canvas, px, py, r)
        // rotating ingredients (raw -> cooked colour)
        val cooked = (stirProgress / 3f).coerceIn(0f, 1f)
        for (i in d.add.indices) {
            val a = stirAngle + Math.PI * 2 * i / d.add.size
            val ing = d.add[i]
            val fx = px + cos(a).toFloat() * r * 0.32f
            val fy = kit.potFoodCy(py, r) + sin(a).toFloat() * r * 0.16f
            canvas.saveLayerAlpha(
                fx - r, fy - r, fx + r, fy + r,
                (255 - cooked * 40).toInt()
            )
            food.draw(canvas, ing, fx, fy, r * 0.26f)
            canvas.restore()
        }
        kit.drawSteam(canvas, px, py - r * 0.85f, r * 0.45f, phaseT)
        // dashed circle hint
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.style = Paint.Style.STROKE
        p.strokeWidth = dp(5f)
        p.pathEffect = DashPathEffect(floatArrayOf(dp(20f), dp(16f)), 0f)
        p.color = 0x66FF7043.toInt()
        canvas.drawCircle(px, kit.potFoodCy(py, r), r * 0.85f, p)
        p.pathEffect = null
        // spoon
        kit.drawSpoon(canvas,
            px + cos(stirAngle) * r * 0.85f,
            kit.potFoodCy(py, r) + sin(stirAngle) * r * 0.42f,
            dp(56f), (stirAngle * 30f) % 360f)
        // progress stars around the pot top
        for (i in 0 until 3) {
            val filled = stirProgress >= i + 1f
            kit.drawStar(canvas, px + (i - 1) * dp(56f), py - r * 1.25f, dp(18f),
                if (filled) 0xFFFFD54F.toInt() else 0x33FFD54F)
        }
    }

    private fun drawPlateStep(canvas: Canvas) {
        val d = dish ?: return
        val (px, py) = potPos()
        val r = potR()
        kit.drawPot(canvas, px * 0.72f, py, r * 0.85f)
        val (vx, vy) = vesselPos()
        when (d.plate) {
            Dish.Plate.DISH -> kit.drawPlate(canvas, vx, vy, dp(110f))
            Dish.Plate.SOUP_BOWL -> kit.drawSoupBowl(canvas, vx, vy, dp(105f), phaseT)
            Dish.Plate.GLASS_BOWL -> kit.drawGlassBowl(canvas, vx, vy, dp(105f))
            Dish.Plate.BAKE_TRAY -> kit.drawBakeTray(canvas, vx, vy, dp(105f))
            Dish.Plate.NOODLE_BOWL -> kit.drawNoodleBowl(canvas, vx, vy, dp(105f), phaseT)
        }
        // plated pile
        for (i in 0 until plated.coerceAtMost(d.add.size)) {
            val a = Math.PI * 2 * i / d.add.size
            food.draw(canvas, d.add[i],
                vx + cos(a).toFloat() * dp(30f),
                vy + sin(a).toFloat() * dp(16f), dp(26f))
        }
        for (f in flies) food.draw(canvas, f.ingredient, f.x, f.y, dp(26f))
    }

    private fun drawServe(canvas: Canvas) {
        val d = dish ?: return
        val (px, py) = parentPos()
        val pr = min(layoutW, layoutH) * 0.14f
        // mouth target: pulsing ring + dashed arc guide (drag the plate here)
        if (serveStage == 0) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val pulse = 1f + 0.12f * sin(phaseT * 3.5f)
            p.style = Paint.Style.STROKE
            p.strokeWidth = dp(6f)
            p.color = 0x88FFB74D.toInt()
            canvas.drawCircle(px, py, pr * 1.5f * pulse, p)
            p.pathEffect = DashPathEffect(floatArrayOf(dp(16f), dp(14f)), 0f)
            p.color = 0x66FF7043.toInt()
            val (rx, ry) = servePlatePos()
            canvas.drawLine(rx, ry, px, py, p)
            p.pathEffect = null
        }
        // parent
        val happy = serveStage == 3
        val jump = if (happy) -abs(sin(happyT * 8f)) * dp(14f) else 0f
        kit.drawParent(canvas, px, py, pr,
            openMouth = serveStage == 2, happy = happy, jumpY = jump)
        // plate: follows the finger while dragging, flies to the mouth after release
        val base = servePlatePos()
        val fx: Float
        val fy: Float
        if (serveStage == 0) {
            fx = base.first
            fy = base.second
        } else {
            val t = easeOutBack(serveT.coerceIn(0f, 1f))
            fx = base.first + (px - base.first) * t
            fy = base.second + (py + pr * 0.5f - base.second) * t
        }
        when (d.plate) {
            Dish.Plate.DISH -> kit.drawPlate(canvas, fx, fy, dp(80f))
            Dish.Plate.SOUP_BOWL -> kit.drawSoupBowl(canvas, fx, fy, dp(72f))
            Dish.Plate.GLASS_BOWL -> kit.drawGlassBowl(canvas, fx, fy, dp(72f))
            Dish.Plate.BAKE_TRAY -> kit.drawBakeTray(canvas, fx, fy, dp(72f))
            Dish.Plate.NOODLE_BOWL -> kit.drawNoodleBowl(canvas, fx, fy, dp(72f))
        }
        val shrink = if (serveStage >= 2) 0.55f else 1f
        for (i in d.add.indices) {
            val a = Math.PI * 2 * i / d.add.size
            food.draw(canvas, d.add[i],
                fx + cos(a).toFloat() * dp(24f) * shrink,
                fy + sin(a).toFloat() * dp(13f) * shrink, dp(20f) * shrink)
        }
        // icon buttons (no text: kids cannot read)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        when {
            serveStage == 3 && dishesDone < DISHES_PER_SESSION -> {
                drawIconButton(canvas, nextButtonRect(),
                    "\u25B6", 0xFF66BB6A.toInt())          // next dish
                drawIconButton(canvas, feedButtonRect(),
                    "\uD83D\uDE0B", 0xFFFFB74D.toInt())      // one more bite
            }
            serveStage == 3 -> drawIconButton(canvas, nextButtonRect(),
                "\uD83D\uDC4B", 0xFFFF7043.toInt())         // bye-bye
        }
        // parent hint (small text for grown-ups)
        if (serveStage >= 2) {
            p.color = 0x885D4037.toInt()
            p.textSize = dp(16f)
            canvas.drawText(context.getString(R.string.parent_hint),
                layoutW / 2f, layoutH * 0.95f, p)
        }
    }

    private fun drawEnd(canvas: Canvas) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.textAlign = Paint.Align.CENTER
        p.color = 0xFFE65100.toInt()
        p.textSize = dp(44f)
        p.isFakeBoldText = true
        canvas.drawText(context.getString(R.string.end_title),
            layoutW / 2f, layoutH * 0.30f, p)
        p.textSize = dp(30f)
        p.color = 0xFF8D6E63.toInt()
        canvas.drawText(context.getString(R.string.end_subtitle),
            layoutW / 2f, layoutH * 0.40f, p)
        // waving pot
        kit.drawPot(canvas, layoutW / 2f, layoutH * 0.52f, dp(70f))
        kit.drawStar(canvas, layoutW * 0.30f, layoutH * 0.50f, dp(20f))
        kit.drawStar(canvas, layoutW * 0.70f, layoutH * 0.50f, dp(20f))
        drawIconButton(canvas, menuButtonRect(),
            "\uD83D\uDC4B", 0xFFFF7043.toInt())   // bye-bye (icon only)
    }

    /** Rounded button showing only a big icon glyph -- no text (kids cannot read). */
    private fun drawIconButton(canvas: Canvas, r: FloatArray, icon: String, color: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = color
        canvas.drawRoundRect(RectF(r[0], r[1], r[0] + r[2], r[1] + r[3]),
            dp(36f), dp(36f), p)
        p.color = Color.WHITE
        p.textAlign = Paint.Align.CENTER
        p.textSize = dp(40f)
        canvas.drawText(icon, r[0] + r[2] / 2f, r[1] + r[3] / 2f + dp(14f), p)
    }

    private fun drawParticles(canvas: Canvas) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (pt in particles) {
            p.color = (pt.color and 0x00FFFFFF) or
                (((pt.life / pt.maxLife).coerceIn(0f, 1f) * 255).toInt() shl 24)
            canvas.drawCircle(pt.x, pt.y, pt.size, p)
        }
        for (r in rings) {
            p.style = Paint.Style.STROKE
            p.strokeWidth = dp(5f)
            val k = 1f - r.life / r.maxLife
            p.color = (r.color and 0x00FFFFFF) or (((1f - k) * 220).toInt() shl 24)
            canvas.drawCircle(r.x, r.y, r.r0 * (1f + k * 1.6f), p)
            p.style = Paint.Style.FILL
        }
    }

    private fun drawFloatTexts(canvas: Canvas) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.textAlign = Paint.Align.CENTER
        p.textSize = dp(30f)
        p.isFakeBoldText = true
        for (f in floatTexts) {
            p.color = (f.color and 0x00FFFFFF) or
                (((f.life / f.maxLife).coerceIn(0f, 1f) * 255).toInt() shl 24)
            canvas.drawText(f.text, f.x, f.y, p)
        }
    }

    /** Always-visible 10-minute countdown chip, top-right during play. */
    private fun drawTimerChip(canvas: Canvas) {
        if (phase == Phase.MENU || phase == Phase.END) return
        val remain = (SESSION_SECONDS - totalTime).coerceAtLeast(0f)
        val mins = (remain / 60f).toInt()
        val secs = (remain % 60f).toInt()
        val label = "%d:%02d".format(mins, secs)
        // colour: calm -> orange < 2 min -> red < 1 min
        val color = when {
            remain < 60f -> 0xFFE53935.toInt()
            remain < 120f -> 0xFFFF7043.toInt()
            else -> 0xFF8D6E63.toInt()
        }
        val w = dp(120f)
        val h = dp(52f)
        val x0 = layoutW - w - dp(16f)
        val y0 = dp(16f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = 0xCCFFFFFF.toInt()
        canvas.drawRoundRect(RectF(x0, y0, x0 + w, y0 + h), dp(26f), dp(26f), p)
        p.color = color
        p.style = Paint.Style.STROKE
        p.strokeWidth = dp(4f)
        canvas.drawRoundRect(RectF(x0, y0, x0 + w, y0 + h), dp(26f), dp(26f), p)
        p.style = Paint.Style.FILL
        // hourglass-ish clock dot + remaining time
        canvas.drawCircle(x0 + dp(26f), y0 + h / 2f, dp(11f), p)
        p.color = 0xCCFFFFFF.toInt()
        canvas.drawCircle(x0 + dp(26f), y0 + h / 2f, dp(5f), p)
        p.color = color
        p.textAlign = Paint.Align.CENTER
        p.textSize = dp(30f)
        p.isFakeBoldText = true
        canvas.drawText(label, x0 + w * 0.64f, y0 + h / 2f + dp(11f), p)
    }

    private fun drawTimeUp(canvas: Canvas) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = 0x88FFF3E0.toInt()
        canvas.drawRect(0f, 0f, layoutW.toFloat(), layoutH.toFloat(), p)
        p.textAlign = Paint.Align.CENTER
        p.color = 0xFFE65100.toInt()
        p.textSize = dp(52f)
        p.isFakeBoldText = true
        canvas.drawText(context.getString(R.string.time_up),
            layoutW / 2f, layoutH * 0.46f, p)
    }

    private fun abs(v: Float): Float = if (v < 0f) -v else v

    private companion object {
        private const val TAG = "LittleKitchen"
        private const val SESSION_SECONDS = 600f     // 10 minutes
        private const val DISHES_PER_SESSION = 2
    }
}
