package team.bjtuss.bjtuselfservice.classroom

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import androidx.activity.ComponentDialog
import androidx.compose.runtime.*
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/** Uses the Activity's real window bounds, never the enclosing room dialog's configuration. */
@Composable
internal fun FullscreenPlaybackWindow(
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit,
) {
    ClassroomContentWindow(onDismissRequest, fullscreen = true, content)
}

@Composable
internal fun ClassroomContentWindow(
    onDismissRequest: () -> Unit,
    fullscreen: Boolean = false,
    content: @Composable () -> Unit,
) {
    val activity = LocalContext.current.findActivity() ?: return
    val owner = LocalLifecycleOwner.current
    val composition = rememberCompositionContext()
    val dismiss by rememberUpdatedState(onDismissRequest)
    val currentContent by rememberUpdatedState(content)
    DisposableEffect(activity, composition, fullscreen) {
        val dialog =
            ComponentDialog(
                activity,
                if (fullscreen) android.R.style.Theme_Black_NoTitleBar_Fullscreen
                else android.R.style.Theme_Black_NoTitleBar,
            )
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val window = requireNotNull(dialog.window)
        window.setBackgroundDrawable(ColorDrawable(Color.BLACK))
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        @Suppress("DEPRECATION")
        run {
            window.statusBarColor = Color.TRANSPARENT
            window.navigationBarColor = Color.TRANSPARENT
        }
        window.attributes =
            window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val view =
            ComposeView(activity).apply {
                setParentCompositionContext(composition)
                setViewCompositionStrategy(
                    ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed
                )
                setContent {
                    CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                        currentContent()
                    }
                }
            }
        dialog.setContentView(
            view,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        dialog.setOnCancelListener { dismiss() }
        if (fullscreen) activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        dialog.show()
        // Native MATCH_PARENT follows rotation on every layout; no cached dp-sized dialog window.
        window.setLayout(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
        )
        val insets = WindowInsetsControllerCompat(window, window.decorView)
        insets.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        val parentInsets =
            WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        insets.isAppearanceLightStatusBars = parentInsets.isAppearanceLightStatusBars
        insets.isAppearanceLightNavigationBars = parentInsets.isAppearanceLightNavigationBars
        if (fullscreen) insets.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            if (fullscreen) insets.show(WindowInsetsCompat.Type.systemBars())
            dialog.dismiss()
            if (fullscreen) activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }
}

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
