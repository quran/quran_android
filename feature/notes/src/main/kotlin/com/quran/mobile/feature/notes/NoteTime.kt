package com.quran.mobile.feature.notes

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.quran.labs.androidquran.common.ui.core.displayTime
import kotlin.time.Instant
import com.quran.mobile.common.ui.core.R as CoreR

/** Whether a screen's times are exact. They are relative again after leaving it, or when [key] changes. */
@Composable
internal fun rememberExactTimes(key: Any? = null): MutableState<Boolean> {
  val isExact = remember(key) { mutableStateOf(false) }
  LifecycleStartEffect(isExact) {
    onStopOrDispose { isExact.value = false }
  }
  return isExact
}

@Composable
internal fun noteTime(at: Instant, isExact: Boolean): String = displayTime(LocalContext.current, at, isExact)

@Composable
internal fun timesActionLabel(isExact: Boolean): String =
  stringResource(if (isExact) CoreR.string.show_relative_times else CoreR.string.show_exact_times)

/** Keeps a time's touch target off the text above it, where a tap opens the note. */
@Composable
internal fun SmallTouchTarget(content: @Composable () -> Unit) {
  val default = LocalViewConfiguration.current
  val small = remember(default) {
    object : ViewConfiguration by default {
      override val minimumTouchTargetSize = DpSize(48.dp, 32.dp)
    }
  }
  CompositionLocalProvider(LocalViewConfiguration provides small, content = content)
}

/** Hints that a time can be tapped. */
internal fun Modifier.dottedLine(color: Color): Modifier = drawBehind {
  val dot = 1.5.dp.toPx()
  val spacing = 3.5.dp.toPx()
  val count = ((size.width - dot) / spacing).toInt() + 1
  val points = List(count) { Offset(dot / 2 + it * spacing, size.height - dot / 2) }
  drawPoints(points, PointMode.Points, color, strokeWidth = dot, cap = StrokeCap.Round, alpha = 0.7f)
}
