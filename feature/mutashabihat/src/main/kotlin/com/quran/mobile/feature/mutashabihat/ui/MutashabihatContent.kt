package com.quran.mobile.feature.mutashabihat.ui

import android.graphics.Typeface
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.mobile.feature.mutashabihat.R
import com.quran.mobile.feature.mutashabihat.data.MutashabihPhrase
import com.quran.mobile.feature.mutashabihat.data.MutashabihPlace
import com.quran.mobile.feature.mutashabihat.presenter.MutashabihatState

/** A phrase can be in dozens of ayat, so only this many are shown until the user asks for all. */
internal const val COLLAPSED_AYAT = 5

@Composable
fun MutashabihatContent(
  state: MutashabihatState,
  uthmaniTypeface: Typeface,
  ayahName: (SuraAyah) -> String,
  onAyahClick: (SuraAyah) -> Unit,
  modifier: Modifier = Modifier
) {
  Surface(color = MaterialTheme.colorScheme.surface, modifier = modifier.fillMaxSize()) {
    when (state) {
      MutashabihatState.Loading -> Box(contentAlignment = Alignment.Center) { CircularProgressIndicator() }
      is MutashabihatState.Loaded -> if (state.phrases.isEmpty()) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(24.dp)) {
          Text(
            text = stringResource(R.string.mutashabihat_none, ayahName(state.ayah)),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center
          )
        }
      } else {
        // a new ayah starts at the top, with its phrases collapsed.
        key(state.ayah) { Phrases(state, uthmaniTypeface, ayahName, onAyahClick) }
      }
    }
  }
}

@Composable
private fun Phrases(
  state: MutashabihatState.Loaded,
  uthmaniTypeface: Typeface,
  ayahName: (SuraAyah) -> String,
  onAyahClick: (SuraAyah) -> Unit
) {
  val expanded = rememberSaveable { mutableStateOf(emptyList<Long>()) }
  val fontFamily = remember(uthmaniTypeface) { FontFamily(uthmaniTypeface) }

  LazyColumn(contentPadding = PaddingValues(vertical = 16.dp)) {
    item(key = "title") {
      Text(
        text = stringResource(R.string.mutashabihat_title, ayahName(state.ayah)),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(horizontal = 20.dp).semantics { heading() }
      )
    }
    state.phrases.forEachIndexed { index, phrase ->
      phrase(
        phrase = phrase,
        verses = state.verses,
        isFirst = index == 0,
        isExpanded = phrase.id in expanded.value,
        onExpand = { expanded.value += phrase.id },
        fontFamily = fontFamily,
        ayahName = ayahName,
        onAyahClick = onAyahClick
      )
    }
  }
}

private fun LazyListScope.phrase(
  phrase: MutashabihPhrase,
  verses: Map<SuraAyah, String>,
  isFirst: Boolean,
  isExpanded: Boolean,
  onExpand: () -> Unit,
  fontFamily: FontFamily,
  ayahName: (SuraAyah) -> String,
  onAyahClick: (SuraAyah) -> Unit
) {
  item(key = "phrase-${phrase.id}", contentType = "phrase") {
    PhraseHeader(phrase, verses[phrase.selected.ayah], isFirst, fontFamily)
  }

  val shown = if (isExpanded) phrase.others else phrase.others.take(COLLAPSED_AYAT)
  items(
    items = shown,
    key = { "place-${phrase.id}-${it.ayah.sura}-${it.ayah.ayah}" },
    contentType = { "place" }
  ) { place ->
    SimilarAyah(ayahName(place.ayah), verses[place.ayah], place, fontFamily) { onAyahClick(place.ayah) }
  }

  if (shown.size < phrase.others.size) {
    item(key = "more-${phrase.id}", contentType = "more") {
      TextButton(onClick = onExpand, modifier = Modifier.padding(horizontal = 8.dp)) {
        Text(stringResource(R.string.mutashabihat_show_all, phrase.others.size))
      }
    }
  }
}

@Composable
private fun PhraseHeader(phrase: MutashabihPhrase, ayahText: String?, isFirst: Boolean, fontFamily: FontFamily) {
  Column(modifier = Modifier.fillMaxWidth()) {
    if (!isFirst) HorizontalDivider(modifier = Modifier.padding(top = 12.dp))
    val text = remember(phrase, ayahText) { ayahText?.let { wordsIn(it, phrase.selected.words.first()) } }
    if (text != null) {
      UthmaniText(
        text = AnnotatedString(text),
        fontFamily = fontFamily,
        fontSize = 24,
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp)
      )
    }
    Text(
      text = pluralStringResource(R.plurals.mutashabihat_other_ayat, phrase.others.size, phrase.others.size),
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
    )
  }
}

@Composable
private fun SimilarAyah(
  name: String,
  text: String?,
  place: MutashabihPlace,
  fontFamily: FontFamily,
  onClick: () -> Unit
) {
  val highlight = SpanStyle(
    color = MaterialTheme.colorScheme.onPrimaryContainer,
    background = MaterialTheme.colorScheme.primaryContainer
  )
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onClick)
      .padding(horizontal = 20.dp, vertical = 12.dp)
  ) {
    Text(
      text = name,
      style = MaterialTheme.typography.titleSmall,
      color = MaterialTheme.colorScheme.primary
    )
    if (text != null) {
      UthmaniText(
        text = remember(text, place, highlight) { highlightWords(text, place.words, highlight) },
        fontFamily = fontFamily,
        fontSize = 20,
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
      )
    }
  }
}

@Composable
private fun UthmaniText(text: AnnotatedString, fontFamily: FontFamily, fontSize: Int, modifier: Modifier = Modifier) {
  Text(
    text = text,
    style = MaterialTheme.typography.bodyLarge.copy(
      textDirection = TextDirection.Rtl,
      fontFamily = fontFamily,
      fontSize = fontSize.sp,
      letterSpacing = 0.sp,
      lineHeight = (fontSize * 1.7f).sp,
      platformStyle = PlatformTextStyle(includeFontPadding = true)
    ),
    modifier = modifier
  )
}

@Preview
@Composable
private fun MutashabihatContentPreview() {
  val selected = SuraAyah(2, 190)
  val other = SuraAyah(3, 13)
  QuranTheme {
    MutashabihatContent(
      state = MutashabihatState.Loaded(
        ayah = selected,
        phrases = listOf(
          MutashabihPhrase(
            id = 1,
            selected = MutashabihPlace(selected, listOf(1..4)),
            others = listOf(MutashabihPlace(other, listOf(9..12)))
          )
        ),
        verses = emptyMap()
      ),
      uthmaniTypeface = Typeface.DEFAULT,
      ayahName = { "${it.sura}:${it.ayah}" },
      onAyahClick = {}
    )
  }
}
