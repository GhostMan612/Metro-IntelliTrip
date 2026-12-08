package com.intellitrip.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import com.intellitrip.ui.theme.Space

/**
 * The Loading | Content | Error grammar of Transportr's `LceAnimator.java`,
 * reimplemented fresh in Compose.
 *
 * Source pattern: `LceAnimator.java` by Hannes Dorfmann (2015), Apache-2.0,
 * in Transportr (`grote/Transportr`, HEAD `35bbbd6f`, file
 * `app/src/main/java/de/grobox/transportr/ui/LceAnimator.java`, 4,365 chars,
 * header + grammar verified live before writing this file). Transportr itself
 * is GPL-3.0-or-later; this one file is the Apache-2.0 exception, and Metro
 * is Apache-2.0, so the reuse is license-compatible with this attribution.
 *
 * Nothing was vendored: the original is a Views helper that manipulates
 * `View` visibility/alpha and reads a dimension resource
 * (`lce_content_view_animation_translate_y`) for its vertical slide. Metro
 * is Compose, so the grammar — not the code — was reimplemented here:
 *
 * - **Loading is instant, never animated.** The original's own comment is
 *   the reason: "No animations, because sometimes loading things is pretty
 *   fast (i.e. retrieve data from memory cache)." A spinner that fades in
 *   for a 50 ms load is a flash, not a transition.
 * - **Content already on screen switches instantly.** The original returns
 *   early when the content view is already visible; new data just appears.
 * - **Content arriving from Loading or Error fades + rises in over 750 ms**
 *   (`LceDurationMillis`, the original's `DURATION`), and the outgoing
 *   view fades out over the same span. The rise is a small fixed offset:
 *   Metro defines no `lce_content_view_animation_translate_y` dimension,
 *   so there is no resource to read.
 * - **Error fades in over 750 ms** from Loading or Content, the same way
 *   the original animates the error view in while the loading view fades
 *   out. The error always carries a retry action.
 *
 * The transition rules live in [lceTransition] as a pure function so they
 * are JVM-unit-testable without a Compose runtime ([LceStateTest]); [Lce]
 * applies the same table per slot.
 */
sealed class LceState<out T> {
    /** Loading. Shown instantly, with no enter animation — the fast path. */
    object Loading : LceState<Nothing>()

    /** Content to show, with the data it renders. */
    data class Content<T>(val data: T) : LceState<T>()

    /** Loading failed; [message] says why and the UI offers a retry. */
    data class Error(val message: String) : LceState<Nothing>()
}

/** How a state change is presented: instantly, or animated over [LceDurationMillis]. */
enum class LceTransition {
    /** No animation — the Loading fast path and the already-visible Content path. */
    INSTANT,

    /** Fade (+ rise for Content) over [LceDurationMillis]. */
    ANIMATED,
}

/** The original animator's duration, in milliseconds. */
const val LceDurationMillis: Int = 750

/**
 * The grammar as a pure decision table (see the file header for the rules).
 *
 * - To [LceState.Loading]: always [LceTransition.INSTANT] — loading is
 *   often brief, so animating it in would flash.
 * - To [LceState.Content] from [LceState.Content]: [LceTransition.INSTANT]
 *   — content already on screen just changes.
 * - To [LceState.Content] from Loading or Error, and to [LceState.Error]
 *   from anything: [LceTransition.ANIMATED].
 */
fun <T> lceTransition(from: LceState<T>?, to: LceState<T>): LceTransition =
    when (to) {
        is LceState.Loading -> LceTransition.INSTANT
        is LceState.Content -> if (from is LceState.Content) {
            LceTransition.INSTANT
        } else {
            LceTransition.ANIMATED
        }
        is LceState.Error -> LceTransition.ANIMATED
    }

/**
 * Renders one [LceState] with the transition table above.
 *
 * Exactly one slot is visible at a time. The Loading slot never animates
 * in; Content and Error fade in over [LceDurationMillis] (Content also
 * rises a little, in place of the original's dimension-resource slide);
 * the outgoing slot fades out over the same span — except when the target
 * is Loading, where everything hides instantly, as `showLoading` does.
 * A Content-to-Content change does not re-enter: the visible content just
 * recomposes with the new data.
 *
 * @param state the state to render.
 * @param onRetry invoked from the default error panel's retry action.
 * @param loadingContent the Loading slot; a centred spinner by default.
 * @param errorContent the Error slot; [EmptyPanel] with a "Try again"
 *   action by default, so no screen invents its own error wording.
 * @param content the Content slot, given the state's data.
 */
@Composable
fun <T> Lce(
    state: LceState<T>,
    modifier: Modifier = Modifier,
    onRetry: () -> Unit = {},
    loadingContent: @Composable () -> Unit = { LceLoadingIndicator() },
    errorContent: @Composable (String) -> Unit = { message ->
        LceErrorPanel(message = message, onRetry = onRetry)
    },
    content: @Composable (T) -> Unit,
) {
    var previousState by remember { mutableStateOf<LceState<T>?>(null) }
    val transition = lceTransition(previousState, state)
    val fade = tween<Float>(LceDurationMillis)
    val slide = tween<IntOffset>(LceDurationMillis)

    // Loading never animates in (the fast path). When the target is
    // Loading, the outgoing slots hide instantly too — showLoading sets
    // visibility directly, it does not animate anything out.
    val loadingEnter: EnterTransition = EnterTransition.None
    val loadingExit: ExitTransition =
        if (state is LceState.Loading) ExitTransition.None else fadeOut(fade)
    // Content rises only when it arrives from Loading or Error; a
    // Content-to-Content change recomposes in place with no re-entry.
    val contentEnter: EnterTransition = if (transition == LceTransition.ANIMATED) {
        fadeIn(fade) + slideInVertically(slide) { LceContentRisePx }
    } else {
        EnterTransition.None
    }
    val contentExit: ExitTransition =
        if (state is LceState.Loading) ExitTransition.None else fadeOut(fade)
    // Error always fades in; it hides instantly only when Loading takes over.
    val errorEnter: EnterTransition = fadeIn(fade)
    val errorExit: ExitTransition =
        if (state is LceState.Loading) ExitTransition.None else fadeOut(fade)

    Box(modifier = modifier) {
        AnimatedVisibility(
            visible = state is LceState.Loading,
            enter = loadingEnter,
            exit = loadingExit,
        ) {
            loadingContent()
        }
        AnimatedVisibility(
            visible = state is LceState.Content,
            enter = contentEnter,
            exit = contentExit,
        ) {
            if (state is LceState.Content) {
                content(state.data)
            }
        }
        AnimatedVisibility(
            visible = state is LceState.Error,
            enter = errorEnter,
            exit = errorExit,
        ) {
            if (state is LceState.Error) {
                errorContent(state.message)
            }
        }
    }

    SideEffect { previousState = state }
}

/** Small fixed rise for incoming content, in place of the original's dimension resource. */
private const val LceContentRisePx: Int = 32

/** Centred spinner for the Loading slot. */
@Composable
fun LceLoadingIndicator(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxWidth().padding(vertical = Space.xl),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator()
    }
}

/**
 * Default Error slot: the shared [EmptyPanel] wording with a retry action,
 * so the error state never renders as a bare message or a dead end.
 */
@Composable
fun LceErrorPanel(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    EmptyPanel(
        title = "Couldn't load",
        body = message,
        actionLabel = "Try again",
        onAction = onRetry,
        modifier = modifier,
    )
}
