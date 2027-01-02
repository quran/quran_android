package com.quran.mobile.feature.ayahmenu

import com.quran.data.model.SuraAyah

sealed interface AyahMenuAction {
  data class Play(val start: SuraAyah, val end: SuraAyah) : AyahMenuAction
  data object ShowTranslation : AyahMenuAction
  data object ShowMutashabihat : AyahMenuAction
  data class Copy(val start: SuraAyah, val end: SuraAyah) : AyahMenuAction
  data class ShareLink(val start: SuraAyah, val end: SuraAyah) : AyahMenuAction
  data class ShareText(val start: SuraAyah, val end: SuraAyah) : AyahMenuAction
  data object Recite : AyahMenuAction
  data class ShowReadingBookmarks(val ayah: SuraAyah) : AyahMenuAction
  data class AddReadingBookmark(val ayah: SuraAyah) : AyahMenuAction
  data class ShowCollections(val ayah: SuraAyah) : AyahMenuAction
  data class AddNote(val start: SuraAyah, val end: SuraAyah) : AyahMenuAction
  data class ShowNotes(val start: SuraAyah, val end: SuraAyah) : AyahMenuAction
}
