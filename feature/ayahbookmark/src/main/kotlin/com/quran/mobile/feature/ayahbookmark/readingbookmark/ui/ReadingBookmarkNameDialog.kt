package com.quran.mobile.feature.ayahbookmark.readingbookmark.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.labs.androidquran.common.ui.core.ReadingBookmarkSlots
import com.quran.labs.androidquran.common.ui.core.icons.BookmarkIcon
import com.quran.mobile.feature.ayahbookmark.R

/** Names a new reading bookmark, or renames one. Only one with a place can go without a name. */
@Composable
fun ReadingBookmarkNameDialog(
  slot: ReadingBookmarkType,
  name: String?,
  isNew: Boolean,
  isNameRequired: Boolean,
  placeName: String? = null,
  onConfirm: (String?) -> Unit,
  onDismiss: () -> Unit
) {
  var text by rememberSaveable(stateSaver = TextFieldValue.Saver) {
    mutableStateOf(TextFieldValue(name.orEmpty(), TextRange(name.orEmpty().length)))
  }
  val focusRequester = remember { FocusRequester() }
  val canConfirm = !isNameRequired || text.text.isNotBlank()
  val confirm = { if (canConfirm) onConfirm(text.text.trim().ifEmpty { null }) }
  val colorName = ReadingBookmarkSlots.displayName(slot, null)
  LaunchedEffect(focusRequester) { focusRequester.requestFocus() }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(stringResource(if (isNew) R.string.readingbookmark_new else R.string.readingbookmark_rename_title))
    },
    text = {
      Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.verticalScroll(rememberScrollState())
      ) {
        if (isNew) Text(stringResource(R.string.readingbookmark_new_body))
        Row(
          horizontalArrangement = Arrangement.spacedBy(14.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          Icon(
            imageVector = BookmarkIcon,
            contentDescription = null,
            tint = colorResource(ReadingBookmarkSlots[slot].colorResourceId)
          )
          OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            singleLine = true,
            label = { Text(stringResource(R.string.readingbookmark_name)) },
            // what it's called without a name
            placeholder = if (isNameRequired) null else { { Text(colorName) } },
            keyboardOptions = KeyboardOptions(
              capitalization = KeyboardCapitalization.Sentences,
              imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(onDone = { confirm() }),
            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester)
          )
        }
        if (placeName != null) Text(stringResource(R.string.readingbookmark_placing_on, placeName))
      }
    },
    confirmButton = {
      TextButton(onClick = confirm, enabled = canConfirm) {
        Text(stringResource(if (isNew) R.string.readingbookmark_add else R.string.readingbookmark_rename))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.ayahbookmark_cancel))
      }
    }
  )
}

@Preview
@Composable
private fun NewReadingBookmarkPreview() {
  QuranTheme {
    ReadingBookmarkNameDialog(
      ReadingBookmarkType.TEAL,
      name = null,
      isNew = true,
      isNameRequired = true,
      placeName = "An-Nisāʾ (Page 77)",
      onConfirm = {},
      onDismiss = {}
    )
  }
}
