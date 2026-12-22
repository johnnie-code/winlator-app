package com.antigem.mt5control

import android.content.ContentResolver
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp

/**
 * Shared Kurenai motion vocabulary.
 *
 * Purposeful, interruptible, physically grounded: springs in the
 * damping 0.86–0.9 / stiffness 380–520 band and FastOutSlowIn 160–240ms for
 * fades and color/alpha changes. All non-essential motion is skipped when the
 * system animator duration scale is 0.
 */
object KurenaiMotion {
    val springSnappy: SpringSpec<Float> = spring(
        dampingRatio = 0.86f,
        stiffness = 500f,
    )
    val springStandard: SpringSpec<Float> = spring(
        dampingRatio = 0.88f,
        stiffness = 440f,
    )
    val springGentle: SpringSpec<Float> = spring(
        dampingRatio = 0.9f,
        stiffness = 380f,
    )

    const val DURATION_FAST = 160
    const val DURATION_STANDARD = 200
    const val DURATION_SLOW = 240

    val fastEasing = FastOutSlowInEasing

    fun <T> fastTween(): androidx.compose.animation.core.TweenSpec<T> =
        tween(DURATION_FAST, easing = fastEasing)

    fun <T> standardTween(): androidx.compose.animation.core.TweenSpec<T> =
        tween(DURATION_STANDARD, easing = fastEasing)

    fun <T> slowTween(): androidx.compose.animation.core.TweenSpec<T> =
        tween(DURATION_SLOW, easing = fastEasing)
}

/**
 * True when the system animator duration scale is 0 (animations disabled).
 * Observes changes to the global setting so toggling developer options or
 * battery saver updates the UI without a restart.
 */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    val resolver = context.contentResolver
    var reduced by remember {
        mutableStateOf(readAnimatorScaleZero(resolver))
    }
    DisposableEffect(resolver) {
        val uri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                reduced = readAnimatorScaleZero(resolver)
            }

            override fun onChange(selfChange: Boolean, uri: Uri?) {
                reduced = readAnimatorScaleZero(resolver)
            }
        }
        try {
            resolver.registerContentObserver(uri, false, observer)
        } catch (_: Exception) {
            // Settings access can be restricted on some devices; default stays animated.
        }
        onDispose {
            try {
                resolver.unregisterContentObserver(observer)
            } catch (_: Exception) {
                // Ignore.
            }
        }
    }
    return reduced
}

private fun readAnimatorScaleZero(resolver: ContentResolver): Boolean {
    return try {
        Settings.Global.getFloat(
            resolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) == 0f
    } catch (_: Exception) {
        false
    }
}

/**
 * Press scale 0.97 over 90ms with an optional haptic tick. When [onClick] is
 * supplied the modifier also handles the click and consumes the touch ripple.
 * For existing clickables use the interaction-source overload instead.
 */
fun Modifier.pressScale(
    enabled: Boolean = true,
    haptic: Boolean = false,
    onClick: (() -> Unit)? = null,
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val reduced = rememberReducedMotion()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !reduced) 0.97f else 1f,
        animationSpec = tween(durationMillis = 90, easing = FastOutSlowInEasing),
        label = "pressScale",
    )
    val haptics = LocalHapticFeedback.current
    val scaled = this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
    if (onClick == null) {
        scaled
    } else {
        scaled.clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
        ) {
            if (haptic) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            onClick()
        }
    }
}

/** Press scale variant for composables that own their clickable/gesture logic. */
fun Modifier.pressScale(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val reduced = rememberReducedMotion()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !reduced) 0.97f else 1f,
        animationSpec = tween(durationMillis = 90, easing = FastOutSlowInEasing),
        label = "pressScale",
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Animated number helper: drives numeric readouts with a gentle spring.
 * Returns the current animated value; pass it through your formatter.
 */
@Composable
fun rememberAnimatedNumber(
    target: Float,
    reducedMotion: Boolean = rememberReducedMotion(),
): Float {
    val value by animateFloatAsState(
        targetValue = target,
        animationSpec = if (reducedMotion) tween(durationMillis = 0) else KurenaiMotion.springGentle,
        label = "animatedNumber",
    )
    return value
}

/** Double convenience wrapper around [rememberAnimatedNumber]. */
@Composable
fun rememberAnimatedNumber(
    target: Double,
    reducedMotion: Boolean = rememberReducedMotion(),
): Double = rememberAnimatedNumber(target.toFloat(), reducedMotion).toDouble()

/**
 * Shared-axis tab transition: fade + 8dp horizontal slide in the direction of
 * travel, 200ms FastOutSlowIn. Collapses to an instant swap when reduced
 * motion is requested.
 */
@Composable
fun SharedAxisContent(
    targetState: Any?,
    modifier: Modifier = Modifier,
    content: @Composable (Any?) -> Unit,
) {
    val reduced = rememberReducedMotion()
    val density = LocalDensity.current
    val slide = with(density) { 8.dp.roundToPx() }
    AnimatedContent(
        targetState = targetState,
        modifier = modifier,
        transitionSpec = {
            if (reduced) {
                ContentTransform(
                    targetContentEnter = fadeIn(tween(0)),
                    initialContentExit = fadeOut(tween(0)),
                )
            } else {
                val forward = (targetState as? Enum<*>)?.ordinal?.let { newOrd ->
                    (initialState as? Enum<*>)?.ordinal?.let { oldOrd -> newOrd >= oldOrd }
                } ?: true
                val enter = fadeIn(tween(KurenaiMotion.DURATION_STANDARD, easing = KurenaiMotion.fastEasing)) +
                    slideInHorizontally(
                        animationSpec = tween(KurenaiMotion.DURATION_STANDARD, easing = KurenaiMotion.fastEasing),
                        initialOffsetX = { if (forward) slide else -slide },
                    )
                val exit = fadeOut(tween(KurenaiMotion.DURATION_FAST, easing = KurenaiMotion.fastEasing)) +
                    slideOutHorizontally(
                        animationSpec = tween(KurenaiMotion.DURATION_FAST, easing = KurenaiMotion.fastEasing),
                        targetOffsetX = { if (forward) -slide else slide },
                    )
                enter togetherWith exit
            }
        },
        label = "sharedAxis",
    ) { state ->
        content(state)
    }
}
