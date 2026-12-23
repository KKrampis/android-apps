package io.github.kkrampis.clipharbor.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.graphics.drawable.Drawable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import coil.imageLoader
import coil.request.ImageRequest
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
    onBack: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    // The video's thumbnail, shown by the player itself as artwork while there is no picture.
    // (A view drawn behind the player doesn't show through its video surface.)
    var artworkDrawable by remember { mutableStateOf<Drawable?>(null) }
    LaunchedEffect(artwork) {
        artworkDrawable = artwork?.let {
            val request = ImageRequest.Builder(context).data(it).allowHardware(false).build()
            context.imageLoader.execute(request).drawable
        }
    }

    Box(modifier) {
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
                view.setFullscreenButtonClickListener(
                    if (audioOnly) null else PlayerView.FullscreenButtonClickListener { onFullscreenChange(it) },
                )
                view.artworkDisplayMode =
                    if (audioOnly) PlayerView.ARTWORK_DISPLAY_MODE_FIT else PlayerView.ARTWORK_DISPLAY_MODE_OFF
                view.defaultArtwork = if (audioOnly) artworkDrawable else null
                // Keep the controls on screen while listening.
                view.controllerShowTimeoutMs = if (audioOnly) 0 else 5000
                view.controllerHideOnTouch = !audioOnly
                if (audioOnly) view.showController()
            },
            modifier = Modifier.fillMaxSize(),
        )
        if (onBack != null) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
                    .background(Color.Black.copy(alpha = 0.45f), CircleShape),
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
        }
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
