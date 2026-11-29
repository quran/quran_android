package com.quran.mobile.feature.translation.inline

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.quran.labs.androidquran.common.ui.core.QuranIcons
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.mobile.feature.translation.R

/** The reader supplies the verse renderer and handles ayah and translation manager navigation. */
@Composable
fun InlineTranslationContent(
  state: InlineTranslationState,
  onNextAyah: () -> Unit,
  onPreviousAyah: () -> Unit,
  onManageTranslations: () -> Unit,
  modifier: Modifier = Modifier,
  verseContent: @Composable (InlineTranslationBody.Verses) -> Unit
) {
  Column(modifier.fillMaxSize().navigationBarsPadding()) {
    if (state.translations.isNotEmpty()) {
      TranslationPicker(state, onManageTranslations)
    }
    Box(Modifier.fillMaxSize()) {
      when (val body = state.body) {
        InlineTranslationBody.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
        InlineTranslationBody.Empty -> Column(
          modifier = Modifier.fillMaxWidth().padding(8.dp),
          horizontalAlignment = Alignment.CenterHorizontally
        ) {
          Text(stringResource(R.string.need_translation), color = MaterialTheme.colorScheme.onSurface)
          Button(onClick = onManageTranslations) {
            Text(stringResource(R.string.get_translations))
          }
        }
        is InlineTranslationBody.Verses -> verseContent(body)
      }
      if (state.translations.isNotEmpty()) {
        FilledTonalIconButton(onClick = onNextAyah, modifier = Modifier.align(AbsoluteAlignment.BottomLeft)) {
          Icon(painterResource(R.drawable.ic_translation_next), stringResource(R.string.next))
        }
        FilledTonalIconButton(onClick = onPreviousAyah, modifier = Modifier.align(AbsoluteAlignment.BottomRight)) {
          Icon(painterResource(R.drawable.ic_translation_previous), stringResource(R.string.previous))
        }
      }
    }
  }
}

@Composable
private fun TranslationPicker(state: InlineTranslationState, onManageTranslations: () -> Unit) {
  val expanded = remember { mutableStateOf(false) }
  Box(Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp)) {
    TextButton(onClick = { expanded.value = true }, modifier = Modifier.fillMaxWidth()) {
      Text(stringResource(R.string.translations), modifier = Modifier.weight(1f))
      Icon(QuranIcons.ExpandMore, contentDescription = null)
    }
    DropdownMenu(expanded = expanded.value, onDismissRequest = { expanded.value = false }) {
      // A second tap can arrive before the settings flow echoes the first selection.
      val selection = remember(state.activeFilenames) { mutableStateOf(state.activeFilenames) }
      state.translations.forEach { translation ->
        val checked = translation.filename in selection.value
        DropdownMenuItem(
          text = { Text(translation.resolveTranslatorName()) },
          leadingIcon = { Checkbox(checked = checked, onCheckedChange = null) },
          modifier = Modifier.semantics {
            role = Role.Checkbox
            toggleableState = ToggleableState(checked)
          },
          onClick = {
            val current = selection.value
            val selected = if (translation.filename in current) {
              current - translation.filename
            } else {
              current + translation.filename
            }
            selection.value = selected
            state.onTranslationsSelected(selected)
          }
        )
      }
      DropdownMenuItem(
        text = { Text(stringResource(R.string.more_translations)) },
        onClick = {
          expanded.value = false
          onManageTranslations()
        }
      )
    }
  }
}

@Preview(showBackground = true)
@Composable
private fun InlineTranslationEmptyPreview() {
  QuranTheme {
    InlineTranslationContent(
      state = InlineTranslationState(emptyList(), emptySet(), InlineTranslationBody.Empty) {},
      onNextAyah = {}, onPreviousAyah = {}, onManageTranslations = {}
    ) {}
  }
}
