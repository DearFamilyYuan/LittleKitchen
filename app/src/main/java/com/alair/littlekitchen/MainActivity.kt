package com.alair.littlekitchen

import android.app.Activity
import android.media.MediaPlayer
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import java.util.Locale

/**
 * Full-screen, kid-proof host for the cooking game.
 *
 * - Immersive sticky fullscreen, re-applied on every focus / system-UI change.
 * - Back key needs a 3-second long press to leave: a mis-tap can never
 *   exit the game (kids can't hold a key that long).
 * - Keeps the screen on, locks to portrait, no dialogs, no exit button.
 * - 10 minutes are up -> freeze on "Time's Up!" and keep reading the
 *   reminder aloud on a loop (10 s pause between plays); never exits.
 */
class MainActivity : Activity() {

    private lateinit var gameView: GameView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // Rotation / dark mode / resize must not recreate the Activity.
        gameView = GameView(this)
        gameView.onTimeUp = { startNoticeLoop() }
        setContentView(gameView)
        window.decorView.setOnSystemUiVisibilityChangeListener {
            applyImmersive()
        }
        applyImmersive()
    }

    @Suppress("DEPRECATION")
    private val immersiveFlags: Int
        get() = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY

    @Suppress("DEPRECATION")
    private fun applyImmersive() {
        window.decorView.systemUiVisibility = immersiveFlags
    }

    @Suppress("DEPRECATION")
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyImmersive()
            gameView.onResumeGame()
        } else {
            gameView.onPauseGame()
        }
    }

    /**
     * Back key: only a 3-second long press leaves the game. KEYCODE_BACK
     * repeats while held, so we schedule the exit on the first DOWN and
     * cancel it on UP/CANCEL. Any shorter press is swallowed.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            when (event.action) {
                KeyEvent.ACTION_DOWN -> {
                    if (event.repeatCount == 0) {
                        gameView.removeCallbacks(backRunnable)
                        gameView.postDelayed(backRunnable, BACK_HOLD_MS)
                    }
                    return true
                }
                KeyEvent.ACTION_UP -> {
                    gameView.removeCallbacks(backRunnable)
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private val backRunnable = Runnable {
        Log.i(TAG, "back long-press confirmed: leaving the game")
        finish()
    }

    /** Time-up reminder voice (locale-picked wav, same rule as the game). */
    private fun noticeResId(): Int = R.raw.timer_notice

    private fun startNoticeLoop() {
        playNotice()
    }

    private fun playNotice() {
        val player = noticePlayer
        if (player == null) {
            noticePlayer = try {
                MediaPlayer.create(this, noticeResId())
            } catch (e: Exception) {
                null
            }
            noticePlayer?.let { scheduleNextNotice(it) } ?: return
            try {
                noticePlayer?.setOnCompletionListener { scheduleNextNotice(it) }
                noticePlayer?.start()
            } catch (e: Exception) {
                Log.w(TAG, "notice playback failed: $e")
            }
            return
        }
        if (isFinishing || isDestroyed) return
        try {
            player.seekTo(0)
            player.setOnCompletionListener { scheduleNextNotice(player) }
            player.start()
        } catch (e: Exception) {
            scheduleNextNotice(player)
        }
    }

    private fun scheduleNextNotice(player: MediaPlayer) {
        gameView.removeCallbacks(noticeRunnable)
        gameView.postDelayed(noticeRunnable, NOTICE_INTERVAL_MS)
    }

    private val noticeRunnable = Runnable { playNotice() }

    override fun onResume() {
        super.onResume()
        applyImmersive()
        gameView.onResumeGame()
        if (gameView.isTimeUp && noticePlayer?.isPlaying != true) {
            playNotice()
        }
    }

    override fun onPause() {
        gameView.onPauseGame()
        gameView.removeCallbacks(noticeRunnable)
        gameView.removeCallbacks(backRunnable)
        noticePlayer?.let {
            if (it.isPlaying) it.pause()
        }
        super.onPause()
    }

    override fun onDestroy() {
        gameView.removeCallbacks(noticeRunnable)
        gameView.removeCallbacks(backRunnable)
        noticePlayer?.release()
        noticePlayer = null
        super.onDestroy()
    }

    private var noticePlayer: MediaPlayer? = null

    private companion object {
        private const val TAG = "LittleKitchen"
        private const val NOTICE_INTERVAL_MS = 10_000L
        private const val BACK_HOLD_MS = 3_000L
    }
}
