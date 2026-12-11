package app.goultra.transfer.ui

import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.media3.common.Player

internal class ScreenAwake(private val window: Window) {
    private val requests = mutableSetOf<Any>()

    fun update(owner: Any, active: Boolean) {
        val wasActive = requests.isNotEmpty()
        if (active) requests.add(owner) else requests.remove(owner)
        val isActive = requests.isNotEmpty()
        if (isActive == wasActive) return
        val flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        if (isActive) window.addFlags(flag) else window.clearFlags(flag)
    }

    fun observe(player: Player): () -> Unit {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (events.containsAny(Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_PLAYBACK_STATE_CHANGED,
                        Player.EVENT_PLAYBACK_SUPPRESSION_REASON_CHANGED, Player.EVENT_PLAYER_ERROR)) refresh(player)
            }

            fun refresh(player: Player) {
                // Buffering is part of an active play request. A seek on a paused player is not.
                update(this, player.playWhenReady && player.playerError == null &&
                    player.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE &&
                    (player.playbackState == Player.STATE_BUFFERING || player.playbackState == Player.STATE_READY))
            }
        }
        player.addListener(listener)
        listener.refresh(player)
        return {
            player.removeListener(listener)
            update(listener, false)
        }
    }
}

internal val LocalScreenAwake = staticCompositionLocalOf<ScreenAwake?> { null }

@Composable
internal fun MediaScreenAwake(window: Window, saving: Boolean, content: @Composable () -> Unit) {
    val awake = remember(window) { ScreenAwake(window) }
    CompositionLocalProvider(LocalScreenAwake provides awake) {
        KeepScreenAwake(saving)
        content()
    }
}

@Composable
internal fun KeepScreenAwake(active: Boolean) {
    val awake = LocalScreenAwake.current ?: return
    if (active) DisposableEffect(awake) {
        val owner = Any()
        awake.update(owner, true)
        onDispose { awake.update(owner, false) }
    }
}

@Composable
internal fun KeepScreenAwake(player: Player) {
    val awake = LocalScreenAwake.current ?: return
    DisposableEffect(awake, player) {
        val stopObserving = awake.observe(player)
        onDispose { stopObserving() }
    }
}
