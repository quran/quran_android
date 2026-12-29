package com.quran.mobile.feature.sync

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.labs.androidquran.common.ui.core.ToastTextStyles
import kotlinx.coroutines.delay
import kotlin.math.abs

private const val ReminderTimeoutMillis = 6_000L
private const val ConfirmationTimeoutMillis = 2_000L
private val MinSideBySideWidth = 260.dp

/** [onDismiss] is for the user dismissing it, and [onTimeout] for it going away by itself. */
@Composable
internal fun SignInReminderToast(
  title: String,
  onSignIn: (() -> Unit)?,
  onDismiss: () -> Unit,
  onTimeout: () -> Unit,
  modifier: Modifier = Modifier
) {
  val duration = if (onSignIn == null) ConfirmationTimeoutMillis else ReminderTimeoutMillis
  val timeoutMillis = LocalAccessibilityManager.current
    ?.calculateRecommendedTimeoutMillis(duration, containsText = true, containsControls = onSignIn != null)
    ?: duration
  val currentOnTimeout by rememberUpdatedState(onTimeout)
  LaunchedEffect(timeoutMillis) {
    delay(timeoutMillis)
    currentOnTimeout()
  }

  val swipeState = rememberSwipeToDismissBoxState()
  val windowWidth = LocalWindowInfo.current.containerSize.width
  SwipeToDismissBox(
    state = swipeState,
    backgroundContent = {},
    onDismiss = { onDismiss() },
    modifier = modifier.semantics {
      liveRegion = LiveRegionMode.Polite
      dismiss {
        onDismiss()
        true
      }
    }
  ) {
    Surface(
      shape = RoundedCornerShape(13.dp),
      color = MaterialTheme.colorScheme.inverseSurface,
      contentColor = MaterialTheme.colorScheme.inverseOnSurface,
      modifier = Modifier
        .fillMaxWidth()
        // on a wide screen, a swipe ends before the toast is off the edge
        .graphicsLayer {
          if (size.width < windowWidth && swipeState.dismissDirection != SwipeToDismissBoxValue.Settled) {
            alpha = (1f - abs(swipeState.requireOffset()) / size.width).coerceIn(0f, 1f)
          }
        }
        .padding(14.dp)
    ) {
      BoxWithConstraints(
        modifier = Modifier.padding(start = 15.dp, top = 13.dp, end = 12.dp, bottom = 13.dp)
      ) {
        if (onSignIn == null) {
          ReminderTitle(title)
        } else if (maxWidth < MinSideBySideWidth * LocalDensity.current.fontScale) {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // weighted so that a short window cuts the message off rather than the button
            ReminderMessage(title, modifier = Modifier.weight(1f, fill = false))
            QuranIdCompactButton(onClick = onSignIn, modifier = Modifier.align(Alignment.End))
          }
        } else {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
          ) {
            ReminderMessage(title, modifier = Modifier.weight(1f))
            QuranIdCompactButton(onClick = onSignIn)
          }
        }
      }
    }
  }
}

@Composable
private fun ReminderTitle(title: String) {
  Text(
    text = title,
    style = ToastTextStyles.title
  )
}

@Composable
private fun ReminderMessage(title: String, modifier: Modifier = Modifier) {
  Column(modifier = modifier) {
    ReminderTitle(title)
    Text(
      text = stringResource(R.string.quran_sync_reminder_subtitle),
      style = ToastTextStyles.body,
      color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = ToastTextStyles.BodyAlpha),
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.padding(top = 2.dp)
    )
  }
}

@Preview
@Preview("dark theme", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview("arabic", locale = "ar")
@Preview("large text", locale = "fr", widthDp = 360, fontScale = 2f)
@Composable
private fun SignInReminderToastPreview() {
  QuranTheme {
    Surface {
      SignInReminderToast(
        title = stringResource(R.string.quran_sync_reminder_collection_created),
        onSignIn = {},
        onDismiss = {},
        onTimeout = {}
      )
    }
  }
}
