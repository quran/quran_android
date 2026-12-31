package com.quran.labs.feature.autoquran.common

import android.content.Context
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaConstants
import com.google.common.collect.ImmutableList
import com.quran.common.search.normalizeNameForSearch
import com.quran.data.model.audio.Qari
import com.quran.data.source.PageProvider
import com.quran.labs.androidquran.common.audio.repository.CurrentQariManager
import com.quran.labs.androidquran.common.audio.util.AudioExtensionDecider
import com.quran.labs.androidquran.common.ui.core.findSuraNameMatches
import com.quran.labs.feature.autoquran.R
import com.quran.labs.feature.autoquran.service.page
import com.quran.mobile.di.qualifier.ApplicationContext
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

class BrowsableSurahBuilder @Inject constructor(
  @param:ApplicationContext private val appContext: Context,
  private val pageProvider: PageProvider,
  private val audioExtensionDecider: AudioExtensionDecider,
  private val downloadedAudioProvider: DownloadedAudioProvider,
  private val qariArtworkProvider: QariArtworkProvider,
  private val recentQariManager: RecentQariManager,
  private val currentQariManager: CurrentQariManager,
) {

  private val qariMediaItem: MediaItem by lazy {
    MediaItem.Builder()
      .setMediaId(QARI_ID)
      .setMediaMetadata(
        MediaMetadata.Builder()
          .setTitle(appContext.getString(R.string.autoquran_qaris_title))
          .setIsBrowsable(true)
          .setMediaType(MediaMetadata.MEDIA_TYPE_MIXED)
          .setIsPlayable(false)
          .build()
      )
      .build()
  }

  private val recentMediaItem: MediaItem by lazy {
    MediaItem.Builder()
      .setMediaId(RECENT_ID)
      .setMediaMetadata(
        MediaMetadata.Builder()
          .setTitle(appContext.getString(R.string.autoquran_recently_played_title))
          .setIsBrowsable(true)
          .setMediaType(MediaMetadata.MEDIA_TYPE_MIXED)
          .setIsPlayable(false)
          .build()
      )
      .build()
  }

  /**
   * Get a list of child [MediaItem]s for a given media id
   */
  suspend fun children(parentId: String): ImmutableList<MediaItem> {
    return withContext(Dispatchers.IO) {
      if (parentId == ROOT_ID) {
        val qaris = pageProvider.getQaris()
        if (recentChildren(qaris).isNotEmpty()) {
          ImmutableList.of(recentMediaItem, qariMediaItem)
        } else {
          ImmutableList.of(qariMediaItem)
        }
      } else if (parentId == RECENT_ID) {
        recentChildren()
      } else if (parentId == QARI_ID) {
        val items = pageProvider.getQaris()
          .filter { it.isGapless }
          .map { qari -> makeMediaItem(qari) }
        ImmutableList.copyOf(items)
      } else {
        val qariId = parentId.substringAfterLast("_").toIntOrNull() ?: -1
        suraMediaItemsForQariId(qariId)
      }
    }
  }

  /**
   * Get a single [MediaItem] for a given media id.
   */
  suspend fun child(mediaId: String): MediaItem? {
    return withContext(Dispatchers.IO) {
      when (mediaId) {
        RECENT_ID -> return@withContext recentMediaItem
        QARI_ID -> return@withContext qariMediaItem
      }

      val qariId = mediaId.substringAfterLast("_").toIntOrNull() ?: -1
      val qari = pageProvider.getQaris().firstOrNull { it.id == qariId }
      when {
        mediaId.startsWith("quran_") && qari != null -> makeMediaItem(qari)
        mediaId.startsWith("recent_") -> {
          val recent = recentPlayback(mediaId)
          if (qari != null && recent != null) {
            makeSuraMediaItem(qari, recent.lastSura, showQariSubtitle = true)
              .buildUpon().setMediaId(mediaId).build()
          } else null
        }
        mediaId.startsWith("sura_") -> {
          val sura = mediaId.substringAfter("_").substringBefore("_").toIntOrNull() ?: -1
          if (qari != null && sura in 1..114) {
            makeSuraMediaItem(qari, sura)
          } else {
            null
          }
        }
        else -> null
      }
    }
  }

  /**
   * Given a [MediaItem], return a list of [MediaItem]s to use as a playlist,
   * including this particular item. This is so that if a person selects a
   * sura, they get the entire mushaf in the queue with the current position
   * being set to the sura's position.
   */
  suspend fun expandMediaItem(mediaId: String): ImmutableList<MediaItem> {
    return withContext(Dispatchers.IO) {
      val qariId = mediaId.substringAfterLast("_").toIntOrNull() ?: -1
      suraMediaItemsForQariId(qariId)
    }
  }

  suspend fun searchCount(query: String): Int = withContext(Dispatchers.IO) {
    findSearchMatches(query).size
  }

  suspend fun search(
    query: String,
    page: Int = 0,
    pageSize: Int = Int.MAX_VALUE,
  ): List<MediaItem> = withContext(Dispatchers.IO) {
    findSearchMatches(query).page(page, pageSize).map { match ->
      if (match.sura == null) {
        makeMediaItem(match.qari, match.qariName)
      } else {
        makeSuraMediaItem(match.qari, match.sura, showQariSubtitle = true, qariName = match.qariName)
      }
    }
  }

  // Keep folder-first, then sura/reciter catalog order shared by counting and paging.
  private fun findSearchMatches(query: String): List<SearchMatch> {
    val searchQuery = query.trim()
    val normalizedQuery = normalizeNameForSearch(searchQuery)
    if (normalizedQuery.isEmpty()) return emptyList()

    val qaris = pageProvider.getQaris()
      .filter { it.isGapless }
      .map { it to appContext.getString(it.nameResource) }
    val filters = parseAudioSearchQuery(searchQuery)
    val matchingQaris = findQariMatches(qaris, filters?.qariName ?: searchQuery)
    val qariFolders = if (filters == null) {
      matchingQaris.map { (qari, name) -> SearchMatch(qari, name) }
    } else {
      emptyList()
    }
    val suraQuery = filters?.suraName ?: searchQuery
    val suraQaris = if (filters?.qariName == null) qaris else matchingQaris
    val matchingSuras = findSuraSearchMatches(suraQuery).flatMap { sura ->
      suraQaris.map { (qari, name) -> SearchMatch(qari, name, sura) }
    }

    return qariFolders + matchingSuras
  }

  private fun findSuraSearchMatches(query: String): Set<Int> {
    val numericSura = query.trim().toIntOrNull()?.takeIf { it in 1..114 }
    return if (numericSura != null) {
      setOf(numericSura)
    } else {
      findSuraNameMatches(appContext, query).keys
    }
  }

  private data class SearchMatch(val qari: Qari, val qariName: String, val sura: Int? = null)

  private fun findQariMatches(
    qaris: List<Pair<Qari, String>>,
    query: String,
  ): List<Pair<Qari, String>> {
    val normalizedQuery = normalizeNameForSearch(query)
    if (normalizedQuery.isEmpty()) return emptyList()

    val searchContexts = listOf(Locale.forLanguageTag("ar"), Locale.ENGLISH).map { locale ->
      val configuration = Configuration(appContext.resources.configuration).apply {
        setLocale(locale)
      }
      appContext.createConfigurationContext(configuration)
    }
    return qaris.filter { (qari, name) ->
      normalizeNameForSearch(name).contains(normalizedQuery) || searchContexts.any { context ->
        normalizeNameForSearch(context.getString(qari.nameResource)).contains(normalizedQuery)
      }
    }
  }

  private fun findSuraMatchesForPlayback(query: String): Set<Int> =
    findSuraNameMatches(appContext, query, exactMatch = true).keys.ifEmpty {
      findSuraNameMatches(appContext, query).keys
    }

  /** Resolves a media ID or search request to a single playable recording. */
  suspend fun resolveForPlayback(request: MediaItem): MediaItem? = withContext(Dispatchers.IO) {
    val qaris = pageProvider.getQaris().filter { it.isGapless }
    if (request.mediaId.isNotEmpty()) {
      val qariId = request.mediaId.substringAfterLast("_").toIntOrNull()
      val qari = qaris.firstOrNull { it.id == qariId }
      if (qari == null) {
        null
      } else {
        if (request.mediaId.startsWith("recent_")) {
          recentPlayback(request.mediaId)?.let { makeSuraMediaItem(qari, it.lastSura) }
        } else if (request.mediaId == "quran_${qari.id}") {
          makeSuraMediaItem(qari, 1)
        } else {
          child(request.mediaId)?.takeIf { it.mediaMetadata.isPlayable == true }
        }
      }
    } else {
      val query = request.requestMetadata.searchQuery
      val namedQaris = qaris.map { it to appContext.getString(it.nameResource) }
      val filters = request.audioSearchQuery(
        findSuraMatches = ::findSuraMatchesForPlayback,
        findQariMatches = { name -> findQariMatches(namedQaris, name).map { it.first.id }.toSet() },
        isExactSuraName = { name -> findSuraNameMatches(appContext, name, exactMatch = true).isNotEmpty() },
      )
      if (query == null && filters == null) return@withContext null

      val suraQuery = filters?.suraName ?: query.takeIf { filters == null }
      val sura = suraQuery?.let {
        findSuraMatchesForPlayback(it).firstOrNull()
      }
      val qariQuery = filters?.qariName
        ?: query?.takeIf { filters == null && sura == null && it.isNotBlank() }
      val candidates = when {
        filters?.suraName != null && sura == null -> emptyList()
        qariQuery != null -> findQariMatches(namedQaris, qariQuery).map { it.first }
        else -> qaris
      }

      if (candidates.isEmpty()) {
        null
      } else {
        val recents = recentQariManager.getRecentQaris().filter { recent ->
          recent.lastSura in 1..114 && candidates.any { it.id == recent.qariId }
        }
        val qari = candidates.firstOrNull { it.id == recents.firstOrNull()?.qariId }
          ?: candidates.firstOrNull { it.id == currentQariManager.currentQariId() }
          ?: candidates.firstOrNull { it.id == pageProvider.getDefaultQariId() }
          ?: candidates.first()
        val startSura = sura ?: recents.firstOrNull { it.qariId == qari.id }?.lastSura ?: 1
        makeSuraMediaItem(qari, startSura)
      }
    }
  }

  /** Resolves a recording to its remote source, bypassing any downloaded local file. */
  suspend fun resolveRemoteForPlayback(mediaId: String): MediaItem? = withContext(Dispatchers.IO) {
    if (!mediaId.startsWith("sura_")) return@withContext null

    val parts = mediaId.split("_")
    if (parts.size != 3) return@withContext null
    val sura = parts[1].toIntOrNull()?.takeIf { it in 1..114 } ?: return@withContext null
    val qariId = parts[2].toIntOrNull() ?: return@withContext null
    val qari = pageProvider.getQaris().firstOrNull { it.id == qariId && it.isGapless }
      ?: return@withContext null
    makeSuraMediaItem(qari, sura, forceStreaming = true)
  }

  /** A null ID selects the latest valid recording for system playback resumption. */
  suspend fun recentPlayback(mediaId: String? = null): RecentQari? = withContext(Dispatchers.IO) {
    if (mediaId != null && !mediaId.startsWith("recent_")) return@withContext null
    val qaris = pageProvider.getQaris().filter { it.isGapless }
    recentQariManager.getRecentQaris().firstOrNull { recent ->
      recent.lastSura in 1..114 && qaris.any { it.id == recent.qariId } &&
        (mediaId == null || mediaId == "recent_${recent.lastSura}_${recent.qariId}")
    }
  }

  /**
   * Return playable [MediaItem]s for the most recently played qaris.
   * Each item represents the last sura played for that qari.
   */
  private fun recentChildren(): ImmutableList<MediaItem> {
    val qaris = pageProvider.getQaris()
    return recentChildren(qaris)
  }

  private fun recentChildren(qaris: List<Qari>): ImmutableList<MediaItem> {
    val recents = recentQariManager.getRecentQaris()
    if (recents.isEmpty()) return ImmutableList.of()
    val items = recents.mapNotNull { recent ->
      val qari = qaris.firstOrNull { it.id == recent.qariId }
      if (qari != null && qari.isGapless && recent.lastSura in 1..114) {
        makeSuraMediaItem(qari, recent.lastSura, showQariSubtitle = true)
          .buildUpon().setMediaId("recent_${recent.lastSura}_${recent.qariId}").build()
      } else {
        null
      }
    }
    return ImmutableList.copyOf(items)
  }

  /**
   * Given the id of a [Qari], return all the [MediaItem]s for that qari.
   * Typically, this is a list of 114 [MediaItem]s, one for each sura.
   */
  private fun suraMediaItemsForQariId(qariId: Int): ImmutableList<MediaItem> {
    val qari = pageProvider.getQaris().firstOrNull { it.id == qariId }
    return if (qari != null) {
      (1..114).map { sura ->
        makeSuraMediaItem(qari, sura)
      }.let { ImmutableList.copyOf(it) }
    } else {
      ImmutableList.of()
    }
  }

  /**
   * Make a [MediaItem] representing a [Qari] folder
   */
  private fun makeMediaItem(
    qari: Qari,
    qariName: String = appContext.getString(qari.nameResource)
  ): MediaItem {
    val mediaId = "quran_${qari.id}"
    val artworkUri = qariArtworkProvider.artworkUriFor(qari)
    return MediaItem.Builder()
      .setMediaId(mediaId)
      .setMediaMetadata(
        MediaMetadata.Builder()
          .setTitle(qariName)
          .setIsBrowsable(true)
          .setMediaType(MediaMetadata.MEDIA_TYPE_ARTIST)
          .apply { setArtworkUri(artworkUri) }
          .setIsPlayable(false)
          .build()
      )
      .build()
  }

  /**
   * Make a [MediaItem] representing a sura for a [Qari]
   */
  @OptIn(UnstableApi::class)
  private fun makeSuraMediaItem(
    qari: Qari,
    sura: Int,
    showQariSubtitle: Boolean = false,
    qariName: String = appContext.getString(qari.nameResource),
    forceStreaming: Boolean = false,
  ): MediaItem {
    val suraName = getSuraName(appContext, sura, wantPrefix = true, wantTranslation = false)
    val localFile = if (forceStreaming) null else downloadedAudioProvider.fileFor(qari, sura)
    val extension = localFile?.extension ?: audioExtensionDecider.audioExtensionForQari(qari)
    val (baseUrl, mimeType) = if (extension == "opus" && qari.opusUrl != null) {
      qari.opusUrl to MimeTypes.AUDIO_OPUS
    } else {
      qari.url to MimeTypes.AUDIO_MPEG
    }
    val uri = localFile?.let(Uri::fromFile)
      ?: Uri.parse(baseUrl + makeThreeDigit(sura) + ".$extension")
    val artworkUri = qariArtworkProvider.suraArtworkUriFor(qari, sura)

    return MediaItem.Builder()
      .setMediaId("sura_${sura}_${qari.id}")
      .setMediaMetadata(
        MediaMetadata.Builder()
          .setIsBrowsable(false)
          .setIsPlayable(true)
          .setTitle(suraName)
          .setDisplayTitle(suraName)
          .setTrackNumber(sura)
          .setTotalTrackCount(114)
          .setArtist(qariName)
          .setExtras(Bundle().apply {
            putLong(
              MediaConstants.EXTRAS_KEY_DOWNLOAD_STATUS,
              if (localFile != null) MediaConstants.EXTRAS_VALUE_STATUS_DOWNLOADED
              else MediaConstants.EXTRAS_VALUE_STATUS_NOT_DOWNLOADED,
            )
          })
          .apply {
            if (showQariSubtitle) setSubtitle(qariName)
            setArtworkUri(artworkUri)
          }
          .build()
      )
      .setMimeType(mimeType)
      .setUri(uri)
      .build()
  }

  companion object {
    const val ROOT_ID = "__ROOT__"
    const val QARI_ID = "__QARI__"
    const val RECENT_ID = "__RECENT__"
  }
}
