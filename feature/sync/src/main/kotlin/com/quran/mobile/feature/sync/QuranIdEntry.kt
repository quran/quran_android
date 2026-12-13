package com.quran.mobile.feature.sync

import android.content.res.Configuration
import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.quran.labs.androidquran.common.ui.core.QuranIcons
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// Quran Foundation's partner-kit colors, kept out of the app palette
private val QuranIdGreen = Color(0xFF1BDAA5)
private val QuranIdDark = Color(0xFF003223)

private const val FocusSettleMillis = 500L

@Composable
internal fun QuranIdButton(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true
) {
  val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
  val bringIntoViewRequester = remember { BringIntoViewRequester() }
  val scope = rememberCoroutineScope()
  val view = LocalView.current
  var keepInViewUntil by remember { mutableLongStateOf(0L) }
  var keepInViewJob by remember { mutableStateOf<Job?>(null) }
  fun keepInView() {
    keepInViewJob?.cancel()
    if (SystemClock.uptimeMillis() < keepInViewUntil) {
      keepInViewJob = scope.launch { bringIntoViewRequester.bringIntoView() }
    }
  }
  Surface(
    shape = RoundedCornerShape(24.dp),
    color = if (isDark) QuranIdGreen else QuranIdDark,
    contentColor = if (isDark) QuranIdDark else QuranIdGreen,
    modifier = modifier.alpha(if (enabled) 1f else 0.5f)
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      modifier = Modifier
        .bringIntoViewRequester(bringIntoViewRequester)
        // a list scrolls to the whole card as focus arrives, which can push the button off screen
        .onFocusEvent {
          keepInViewUntil = if (it.isFocused && !view.isInTouchMode) SystemClock.uptimeMillis() + FocusSettleMillis else 0L
          keepInView()
        }
        .onGloballyPositioned { keepInView() }
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(start = 6.dp, top = 6.dp, end = 20.dp, bottom = 6.dp)
    ) {
      Image(
        painter = painterResource(if (isDark) R.drawable.quran_id_mark else R.drawable.quran_id_mark_on_dark),
        contentDescription = null,
        modifier = Modifier.size(36.dp)
      )
      Text(
        text = stringResource(R.string.quran_sync_sign_in),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Medium
      )
    }
  }
}

@Composable
internal fun QuranIdEntry(
  onSignIn: () -> Unit,
  modifier: Modifier = Modifier,
  signInEnabled: Boolean = true
) {
  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(12.dp),
    modifier = modifier
  ) {
    Text(
      text = stringResource(R.string.quran_sync_entry_title),
      style = MaterialTheme.typography.headlineSmall,
      fontFamily = FontFamily.Serif,
      textAlign = TextAlign.Center,
      modifier = Modifier.semantics { heading() }
    )
    Text(
      text = stringResource(R.string.quran_sync_entry_subtitle),
      style = MaterialTheme.typography.bodyLarge,
      textAlign = TextAlign.Center
    )
    QuranIdButton(
      onClick = onSignIn,
      enabled = signInEnabled,
      modifier = Modifier.padding(top = 4.dp)
    )
  }
}

@Composable
internal fun QuranIdFootnote(modifier: Modifier = Modifier) {
  Text(
    text = stringResource(R.string.quran_sync_footnote),
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    textAlign = TextAlign.Center,
    modifier = modifier
  )
}

@Composable
internal fun QuranIdEntryCard(
  onSignIn: () -> Unit,
  modifier: Modifier = Modifier,
  signInEnabled: Boolean = true,
  onDismiss: (() -> Unit)? = null
) {
  val dismissBringIntoView = remember { BringIntoViewRequester() }
  val scope = rememberCoroutineScope()
  Surface(
    shape = RoundedCornerShape(20.dp),
    color = MaterialTheme.colorScheme.secondaryContainer,
    modifier = modifier.fillMaxWidth()
  ) {
    Box {
      Column {
        QuranIdEntry(
          onSignIn = onSignIn,
          signInEnabled = signInEnabled,
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = if (onDismiss == null) 16.dp else 40.dp, vertical = 24.dp)
        )
        HorizontalDivider()
        QuranIdFootnote(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
        )
      }
      if (onDismiss != null) {
        IconButton(
          onClick = onDismiss,
          modifier = Modifier
            .align(Alignment.TopEnd)
            // focus can move here from the button without the list noticing
            .bringIntoViewRequester(dismissBringIntoView)
            .onFocusEvent { if (it.isFocused) scope.launch { dismissBringIntoView.bringIntoView() } }
        ) {
          Icon(
            imageVector = QuranIcons.Close,
            contentDescription = stringResource(R.string.quran_sync_bookmarks_cta_dismiss),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
          )
        }
      }
    }
  }
}

@Preview
@Preview("dark theme", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun QuranIdEntryCardPreview() {
  QuranTheme {
    Surface {
      Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(16.dp)
      ) {
        QuranIdEntryCard(onSignIn = {})
        QuranIdEntryCard(onSignIn = {}, onDismiss = {})
      }
    }
  }
}
