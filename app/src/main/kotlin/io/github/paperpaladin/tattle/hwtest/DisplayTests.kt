// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.hwtest

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import io.github.paperpaladin.tattle.R
import kotlinx.coroutines.delay

private val panelColours = listOf(Color.Red, Color.Green, Color.Blue, Color.White, Color.Black, Color.Gray)

/** Solid colours, one per tap. Pass is the user's judgement of stains, tints and lit or dark pixels. */
@Composable
internal fun ColoursTest(finish: Finish) {
    StepsPanel(finish, stringResource(R.string.hwtest_display_colours_help), panelColours.size) { step ->
        Box(Modifier.fillMaxSize().background(panelColours[step]))
    }
}

private val rampColours = listOf(Color.White, Color.White, Color.Red, Color.Green, Color.Blue)

/** Black-to-colour ramps across and down the panel. Visible bands instead of a smooth ramp suggest low colour depth. */
@Composable
internal fun GradientsTest(finish: Finish) {
    StepsPanel(finish, stringResource(R.string.hwtest_display_gradients_help), rampColours.size) { step ->
        // Step 1 is the vertical grey ramp; the others run left to right.
        val ramp = listOf(Color.Black, rampColours[step])
        Box(Modifier.fillMaxSize().background(if (step == 1) Brush.verticalGradient(ramp) else Brush.horizontalGradient(ramp)))
    }
}

/** One mid-grey screen, for spotting ghost images of the status bar, navigation bar or a keyboard. */
@Composable
internal fun BurnInTest(finish: Finish) {
    StepsPanel(finish, stringResource(R.string.hwtest_display_burn_in_help), 1) {
        Box(Modifier.fillMaxSize().background(Color(0xFF808080)))
    }
}

/** How far the sweep line moves between frames, and how long it waits: every pixel column and row is lit once. */
private const val SWEEP_LINE_PX = 4f
private const val SWEEP_STEP_MS = 30L

/**
 * A bright line crossing a black screen left to right and then top to bottom, then a dark line over a white
 * screen the same two ways. A pixel stuck dark or lit shows as a gap or a dot as the line passes.
 */
@Composable
internal fun DeadPixelTest(finish: Finish) {
    var started by remember { mutableStateOf(false) }
    var phase by remember { mutableIntStateOf(0) }
    var pos by remember { mutableFloatStateOf(0f) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    LaunchedEffect(started, size) {
        if (!started || size == IntSize.Zero) return@LaunchedEffect
        while (phase < 4) {
            val extent = if (phase % 2 == 0) size.width else size.height
            while (pos < extent) {
                delay(SWEEP_STEP_MS)
                pos += SWEEP_LINE_PX
            }
            pos = 0f
            phase++
        }
    }
    val inverse = phase >= 2
    FullScreenPanel(finish, verdict = phase >= 4, onTap = { if (!started) started = true else phase = 4 }) {
        Canvas(Modifier.fillMaxSize().onSizeChanged { size = it }) {
            drawRect(if (inverse) Color.White else Color.Black)
            if (started && phase < 4) {
                val line = if (inverse) Color.Black else Color.White
                if (phase % 2 == 0) drawRect(line, Offset(pos, 0f), Size(SWEEP_LINE_PX, this.size.height))
                else drawRect(line, Offset(0f, pos), Size(this.size.width, SWEEP_LINE_PX))
            }
        }
        if (!started) InstructionChip(stringResource(R.string.hwtest_display_dead_help))
    }
}
