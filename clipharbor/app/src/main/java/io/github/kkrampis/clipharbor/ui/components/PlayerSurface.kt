package io.github.kkrampis.clipharbor.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun PlayerSurface(
    player: Player,
    fullscreen: Boolean,
    onFullscreenChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    audioOnly: Boolean = false,
    artwork: String? = null,
) {
    Box(modifier) {
        if (audioOnly) {
            // Sound-only playback has no picture, so the video's thumbnail shows behind the controls.
            AsyncImage(
                model = artwork,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    this.player = player
                    setShowNextButton(false)
                    setShowPreviousButton(false)
                    setFullscreenButtonClickListener { onFullscreenChange(it) }
                }
            },
            update = { view ->
                view.player = player
                view.setFullscreenButtonState(fullscreen)
                // The full-screen button only shows while a listener is set; there is no picture to enlarge when listening.
                view.setFullscreenButtonClickListener(if (audioOnly) null else PlayerView.FullscreenButtonClickListener { onFullscreenChange(it) })
                view.setShutterBackgroundColor(if (audioOnly) AndroidColor.TRANSPARENT else AndroidColor.BLACK)
                view.setBackgroundColor(if (audioOnly) AndroidColor.TRANSPARENT else AndroidColor.BLACK)
                // Keep the controls on screen while listening; there is nothing behind them to see.
                view.controllerShowTimeoutMs = if (audioOnly) 0 else 5000
                view.controllerHideOnTouch = !audioOnly
                if (audioOnly) view.showController()
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/**
 * Pauses playback when the app goes to the background, unless [enabled] is false
 * (sound-only playback keeps going with the screen off).
 */
@Composable
fun PauseOnStop(player: Player, enabled: Boolean = true) {
    val owner = LocalLifecycleOwner.current
    val currentEnabled by rememberUpdatedState(enabled)
    DisposableEffect(owner, player) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && currentEnabled) player.pause()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
}

/** Landscape with hidden system bars while [fullscreen] is true. */
@Composable
fun FullscreenEffect(fullscreen: Boolean) {
    val activity = LocalContext.current.findActivity() ?: return
    DisposableEffect(fullscreen) {
        val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        if (fullscreen) {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (fullscreen) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }
}

fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}
