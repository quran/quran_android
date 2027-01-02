package com.quran.labs.feature.autoquran.common

import android.os.Bundle
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.audio.Qari
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import com.quran.labs.androidquran.common.audio.R as AudioR

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class BrowsableSurahBuilderTest {

  private lateinit var fixture: AutoQuranTestFixture
  private val recentQariManager get() = fixture.recentQariManager
  private val builder get() = fixture.builder
  private var qaris: List<Qari>
    get() = fixture.qaris
    set(value) { fixture.qaris = value }

  @Before
  fun setUp() {
    fixture = AutoQuranTestFixture(RuntimeEnvironment.getApplication())
  }

  @Test
  fun `root has 1 child when recents are empty`() = runTest {
    val children = builder.children(BrowsableSurahBuilder.ROOT_ID)
    assertThat(children).hasSize(1)
  }

  @Test
  fun `root has 2 children when recents are non-empty`() = runTest {
    recentQariManager.recordQari(qariId = 1, sura = 36)
    val children = builder.children(BrowsableSurahBuilder.ROOT_ID)
    assertThat(children).hasSize(2)
  }

  @Test
  fun `root hides recents when stored entries are stale`() = runTest {
    recentQariManager.recordQari(qariId = 99, sura = 36)

    val children = builder.children(BrowsableSurahBuilder.ROOT_ID)
    val recentChildren = builder.children(BrowsableSurahBuilder.RECENT_ID)

    assertThat(children).hasSize(1)
    assertThat(recentChildren).isEmpty()
  }

  @Test
  fun `child returns browsable parents`() = runTest {
    val recentItem = builder.child(BrowsableSurahBuilder.RECENT_ID)
    val qariRootItem = builder.child(BrowsableSurahBuilder.QARI_ID)
    val qariItem = builder.child("quran_1")

    assertThat(recentItem?.mediaMetadata?.isBrowsable).isTrue()
    assertThat(qariRootItem?.mediaMetadata?.isBrowsable).isTrue()
    assertThat(qariItem?.mediaMetadata?.isBrowsable).isTrue()
  }

  @Test
  fun `sura search returns playable recordings for every gapless reciter`() = runTest {
    val items = builder.search("baqarah")

    assertThat(items.map { it.mediaId })
      .containsExactly("sura_2_1", "sura_2_2", "sura_2_3").inOrder()
    val context = RuntimeEnvironment.getApplication()
    for ((index, item) in items.withIndex()) {
      val qari = qaris[index]
      assertThat(item.mediaMetadata.isPlayable).isTrue()
      assertThat(item.mediaMetadata.isBrowsable).isFalse()
      assertThat(item.mediaMetadata.subtitle.toString()).isEqualTo(context.getString(qari.nameResource))
      assertThat(item.localConfiguration?.uri.toString()).isEqualTo("${qari.url}002.mp3")
    }
  }

  @Test
  fun `sura search uses shared name normalization`() = runTest {
    for (query in listOf("FĀTIH", " al fatihah ", "الفَاتِحَةِ")) {
      assertThat(builder.search(query).map { it.mediaId })
        .containsExactly("sura_1_1", "sura_1_2", "sura_1_3").inOrder()
    }
  }

  @Test
  fun `sura search accepts chapter numbers`() = runTest {
    assertThat(builder.search("1").map { it.mediaId })
      .containsExactly("sura_1_1", "sura_1_2", "sura_1_3").inOrder()
  }

  @Test
  @Config(qualifiers = "ru")
  fun `sura search matches current locale Arabic and English names`() = runTest {
    for (query in listOf("Бакара", "البقرة", "baqarah")) {
      assertThat(builder.search(query).map { it.mediaId })
        .containsExactly("sura_2_1", "sura_2_2", "sura_2_3").inOrder()
    }
  }

  @Test
  fun `reciter search returns matching gapless folders`() = runTest {
    for ((query, mediaId) in listOf(" CoPy " to "quran_1", "cut" to "quran_3")) {
      val items = builder.search(query)

      assertThat(items.map { it.mediaId }).containsExactly(mediaId)
      assertThat(items.single().mediaMetadata.isBrowsable).isTrue()
      assertThat(items.single().mediaMetadata.isPlayable).isFalse()
    }
  }

  @Test
  fun `reciter search ignores case accents and separators`() = runTest {
    qaris = listOf(qaris.first().copy(nameResource = AudioR.string.qari_abdulbaset_gapless))

    for (query in listOf("ABD AL BASIT", "Ābd Al-Bāsit", "abdalbasit")) {
      val items = builder.search(query)

      assertThat(items.map { it.mediaId }).containsExactly("quran_1")
      assertThat(items.single().mediaMetadata.title.toString()).isEqualTo("Abd Al-Basit")
    }
  }

  @Test
  fun `reciter search matches Arabic names and ignores marks and alif variants`() = runTest {
    qaris = listOf(qaris.first().copy(nameResource = AudioR.string.qari_shatri_gapless))

    for (query in listOf("أبو بكر", "ابو بكر", "أَبُو بَكْر الشَّـاطري")) {
      val items = builder.search(query)

      assertThat(items.map { it.mediaId }).containsExactly("quran_1")
      assertThat(items.single().mediaMetadata.title.toString()).isEqualTo("Abu Bakr Ash-Shatri")
    }
  }

  @Test
  @Config(qualifiers = "ru")
  fun `reciter search matches current locale Arabic and English without changing display names`() = runTest {
    qaris = listOf(qaris.first().copy(nameResource = AudioR.string.qari_minshawi_murattal_gapless))

    for (query in listOf("Миншави", "المنشاوي", "Minshawi")) {
      val items = builder.search(query)

      assertThat(items.map { it.mediaId }).containsExactly("quran_1")
      assertThat(items.single().mediaMetadata.title.toString()).isEqualTo("Мухаммад Сиддик аль-Миншави")
    }
  }

  @Test
  fun `reciter search preserves catalog order and excludes gapped variants`() = runTest {
    qaris = listOf(
      qaris[2].copy(nameResource = AudioR.string.qari_abdulbaset_mujawwad_gapless),
      qaris[0].copy(nameResource = AudioR.string.qari_abdulbaset_gapless),
      qaris[3].copy(nameResource = AudioR.string.qari_abdulbaset),
    )

    for (query in listOf("abd al basit", "عبد الباسط")) {
      assertThat(builder.search(query).map { it.mediaId })
        .containsExactly("quran_3", "quran_1").inOrder()
    }
  }

  @Test
  fun `blank and unmatched searches return no results`() = runTest {
    for (query in listOf("", "  ", "!!!", "-'", "َ", "ـ", "no match")) {
      assertThat(builder.search(query)).isEmpty()
    }
  }

  @Test
  @Config(qualifiers = "ru")
  fun `search counts and pages agree across query forms and languages`() = runTest {
    qaris = listOf(qaris[0], qaris[1], qaris[2].copy(nameResource = AudioR.string.qari_minshawi_murattal_gapless))

    for (query in listOf(
      " QĀF ", "Surah Qaf", "سُورَة قٓ", "Бакара",
      "Minshawi", "المِنشاوي", "Миншави",
      "Surah al baqarah BY MÍNSHĀWI", "سورة البقرة بصوت المنشاوي", "Бакара by Миншави",
    )) {
      val allItems = builder.search(query)
      val count = builder.searchCount(query)
      assertThat(allItems).isNotEmpty()
      assertThat(count).isEqualTo(allItems.size)

      for (pageSize in listOf(1, 2, 4)) {
        val pageCount = (count + pageSize - 1) / pageSize
        val pages = (0 until pageCount).map { builder.search(query, it, pageSize) }
        assertThat(pages.flatten()).containsExactlyElementsIn(allItems).inOrder()
        assertThat(builder.search(query, pageCount, pageSize)).isEmpty()
      }
    }
  }

  @Test
  @Config(qualifiers = "ru")
  fun `pages cross from reciter folders to suras in catalog order and build only requested items`() = runTest {
    qaris = listOf(
      qaris[2].copy(nameResource = AudioR.string.qari_minshawi_murattal_gapless),
      qaris[0].copy(nameResource = AudioR.string.qari_minshawi_murattal_gapless),
      qaris[1],
      qaris[3].copy(nameResource = AudioR.string.qari_minshawi_murattal_gapless),
    )
    val query = "Мухаммад"

    assertThat(builder.searchCount(query)).isEqualTo(5)
    assertThat(fixture.artworkUriRequests).isEqualTo(0)

    val firstPage = builder.search(query, 0, 3)
    assertThat(firstPage.map { it.mediaId })
      .containsExactly("quran_3", "quran_1", "sura_47_3").inOrder()
    assertThat(fixture.artworkUriRequests).isEqualTo(3)
    assertThat(firstPage.first().mediaMetadata.isBrowsable).isTrue()
    assertThat(firstPage.last().mediaMetadata.isPlayable).isTrue()
    assertThat(firstPage.last().mediaMetadata.subtitle.toString()).isEqualTo("Мухаммад Сиддик аль-Миншави")
    assertThat(firstPage.last().localConfiguration?.uri.toString()).isEqualTo("https://example.com/3/047.mp3")

    assertThat(builder.search(query, 1, 3).map { it.mediaId })
      .containsExactly("sura_47_1", "sura_47_2").inOrder()
    assertThat(fixture.artworkUriRequests).isEqualTo(5)

    assertThat(builder.search(query, 2, 3)).isEmpty()
    assertThat(builder.search(query, 1, 5)).isEmpty()
    assertThat(fixture.artworkUriRequests).isEqualTo(5)
  }

  @Test
  fun `counting a large result set builds no items and a small page builds only its items`() = runTest {
    val template = qaris.first()
    qaris = (1..128).map { template.copy(id = it) }

    // Exercise both folder and playable results through their actual item builders.
    for (query in listOf("copy", "baqarah")) {
      val previousRequests = fixture.artworkUriRequests
      assertThat(builder.searchCount(query)).isEqualTo(128)
      assertThat(fixture.artworkUriRequests).isEqualTo(previousRequests)

      val items = builder.search(query, 10, 2)
      val prefix = if (query == "copy") "quran" else "sura_2"
      assertThat(items.map { it.mediaId }).containsExactly("${prefix}_21", "${prefix}_22").inOrder()
      assertThat(fixture.artworkUriRequests).isEqualTo(previousRequests + 2)
    }
  }

  @Test
  fun `empty searches have zero counts and empty pages without constructing items`() = runTest {
    for (query in listOf("", "  ", "!!!", "َ", "no match", "surah", "Surah cut", "by cut", "baqarah by")) {
      assertThat(builder.searchCount(query)).isEqualTo(0)
      assertThat(builder.search(query, 0, 2)).isEmpty()
      assertThat(builder.search(query, 1, 2)).isEmpty()
      assertThat(builder.search(query, 0, Int.MAX_VALUE)).isEmpty()
    }
    qaris = emptyList()
    assertThat(builder.searchCount("baqarah")).isEqualTo(0)
    assertThat(builder.search("baqarah", 0, 2)).isEmpty()
    assertThat(fixture.artworkUriRequests).isEqualTo(0)
  }

  @Test
  fun `search pagination supports unbounded sizes and large offsets without overflow`() = runTest {
    assertThat(builder.search("baqarah", 1, Int.MAX_VALUE)).isEmpty()
    assertThat(builder.search("baqarah", 2, Int.MAX_VALUE)).isEmpty()
    assertThat(builder.search("baqarah", Int.MAX_VALUE, 2)).isEmpty()
    assertThat(builder.search("baqarah", Int.MAX_VALUE, Int.MAX_VALUE)).isEmpty()
    assertThat(fixture.artworkUriRequests).isEqualTo(0)

    assertThat(builder.search("baqarah", 0, Int.MAX_VALUE).map { it.mediaId })
      .containsExactly("sura_2_1", "sura_2_2", "sura_2_3").inOrder()
    assertThat(fixture.artworkUriRequests).isEqualTo(3)
  }

  @Test
  fun `sura search results resolve and expand to the reciters full queue`() = runTest {
    val result = builder.search("baqarah").last()
    val resolved = builder.child(result.mediaId)
    val queue = builder.expandMediaItem(result.mediaId)

    assertThat(resolved?.localConfiguration?.uri).isEqualTo(result.localConfiguration?.uri)
    assertThat(queue).hasSize(114)
    assertThat(queue[1].mediaId).isEqualTo(result.mediaId)
    assertThat(queue.first().mediaId).isEqualTo("sura_1_3")
    assertThat(queue.last().mediaId).isEqualTo("sura_114_3")
  }

  @Test
  fun `voice sura requests prefer the recent reciter over the selected reciter`() = runTest {
    fixture.currentQariManager.setCurrentQari(2)
    recentQariManager.recordQari(3, 36)

    for (query in listOf("baqarah", "البقرة")) {
      val item = builder.resolveForPlayback(searchRequest(query))

      assertThat(item?.mediaId).isEqualTo("sura_2_3")
      assertThat(item?.localConfiguration?.uri.toString()).isEqualTo("https://example.com/3/002.mp3")
    }
  }

  @Test
  fun `voice sura requests prefer exact names while browsing keeps partial matches`() = runTest {
    fixture.currentQariManager.setCurrentQari(2)
    recentQariManager.recordQari(3, 36)

    for ((query, exactSura, firstPartialSura) in listOf(
      Triple("Qaf", 50, 46),
      Triple("An-Nas", 114, 110),
      Triple("ق", 50, 2),
    )) {
      val item = builder.resolveForPlayback(searchRequest(query))
      val browsableResults = builder.search(query).filter { it.mediaMetadata.isPlayable == true }

      assertThat(item?.mediaId).isEqualTo("sura_${exactSura}_3")
      assertThat(browsableResults.first().mediaMetadata.trackNumber).isEqualTo(firstPartialSura)
      assertThat(browsableResults.map { it.mediaMetadata.trackNumber }).contains(exactSura)
    }
  }

  @Test
  @Config(qualifiers = "ru")
  fun `voice exact sura matches use current locale Arabic and English names`() = runTest {
    fixture.currentQariManager.setCurrentQari(2)

    for (query in listOf("Каф", " QĀF ", "قٓ")) {
      assertThat(builder.resolveForPlayback(searchRequest(query))?.mediaId).isEqualTo("sura_50_2")
    }
  }

  @Test
  fun `voice sura requests fall back to partial matches when no exact name matches`() = runTest {
    fixture.currentQariManager.setCurrentQari(2)

    assertThat(builder.resolveForPlayback(searchRequest("baqar"))?.mediaId).isEqualTo("sura_2_2")
  }

  @Test
  fun `voice requests ignore stale gapped and invalid recent entries`() = runTest {
    fixture.currentQariManager.setCurrentQari(3)
    recentQariManager.recordQari(2, 18)
    recentQariManager.recordQari(99, 36)
    recentQariManager.recordQari(4, 36)
    recentQariManager.recordQari(3, 115)

    assertThat(builder.resolveForPlayback(searchRequest("baqarah"))?.mediaId).isEqualTo("sura_2_2")
    assertThat(builder.resolveForPlayback(searchRequest(""))?.mediaId).isEqualTo("sura_18_2")
  }

  @Test
  fun `voice sura requests fall back through selected default and first gapless reciter`() = runTest {
    fixture.currentQariManager.setCurrentQari(2)
    assertThat(builder.resolveForPlayback(searchRequest("baqarah"))?.mediaId).isEqualTo("sura_2_2")

    fixture.currentQariManager.setCurrentQari(4)
    fixture.defaultQariId = 3
    assertThat(builder.resolveForPlayback(searchRequest("baqarah"))?.mediaId).isEqualTo("sura_2_3")

    fixture.currentQariManager.setCurrentQari(99)
    fixture.defaultQariId = 4
    assertThat(builder.resolveForPlayback(searchRequest("baqarah"))?.mediaId).isEqualTo("sura_2_1")
  }

  @Test
  fun `voice reciter requests start at their last sura or Fatihah`() = runTest {
    assertThat(builder.resolveForPlayback(searchRequest("cut"))?.mediaId).isEqualTo("sura_1_3")

    recentQariManager.recordQari(3, 36)
    recentQariManager.recordQari(2, 18)
    assertThat(builder.resolveForPlayback(searchRequest("cut"))?.mediaId).isEqualTo("sura_36_3")
  }

  @Test
  fun `voice reciter requests choose a recent matching variant`() = runTest {
    qaris = listOf(
      qaris[0].copy(nameResource = AudioR.string.qari_abdulbaset_gapless),
      qaris[2].copy(nameResource = AudioR.string.qari_abdulbaset_mujawwad_gapless),
    )
    recentQariManager.recordQari(3, 36)

    for (query in listOf("abd al basit", "عبد الباسط")) {
      assertThat(builder.resolveForPlayback(searchRequest(query))?.mediaId).isEqualTo("sura_36_3")
    }
  }

  @Test
  fun `empty voice requests use the last selection or Fatihah`() = runTest {
    fixture.currentQariManager.setCurrentQari(2)
    assertThat(builder.resolveForPlayback(searchRequest(""))?.mediaId).isEqualTo("sura_1_2")

    recentQariManager.recordQari(3, 36)
    for (query in listOf("", "  ")) {
      assertThat(builder.resolveForPlayback(searchRequest(query))?.mediaId).isEqualTo("sura_36_3")
    }
  }

  @Test
  fun `unmatched voice requests do not fall back to recent playback`() = runTest {
    recentQariManager.recordQari(3, 36)

    for (query in listOf("no match", "!!!", "َ")) {
      assertThat(builder.resolveForPlayback(searchRequest(query))).isNull()
    }
    qaris = emptyList()
    assertThat(builder.resolveForPlayback(searchRequest(""))).isNull()
    assertThat(builder.resolveForPlayback(searchRequest("baqarah"))).isNull()
  }

  @Test
  fun `explicit media IDs take precedence over search metadata`() = runTest {
    recentQariManager.recordQari(3, 36)
    val request = searchRequest("baqarah").buildUpon().setMediaId("sura_18_2").build()

    assertThat(builder.resolveForPlayback(request)?.mediaId).isEqualTo("sura_18_2")
    val folder = MediaItem.Builder().setMediaId("quran_3").build()
    assertThat(builder.resolveForPlayback(folder)?.mediaId).isEqualTo("sura_1_3")
  }

  @Test
  fun `invalid and unsupported playback IDs are rejected`() = runTest {
    for (id in listOf("", "__QARI__", "unknown_1", "quran_99", "quran_4", "sura_2_4", "sura_115_1")) {
      assertThat(builder.resolveForPlayback(MediaItem.Builder().setMediaId(id).build())).isNull()
    }
  }

  @Test
  fun `combined searches match both names across languages and normalization`() = runTest {
    qaris = listOf(qaris[0], qaris[2].copy(nameResource = AudioR.string.qari_minshawi_murattal_gapless))
    recentQariManager.recordQari(1, 18)

    for (query in listOf(
      "Al-Baqarah by Minshawi",
      "  Surah al baqarah BY MÍNSHĀWI  ",
      "سُورَة البَقَرَة بصَوْت المِنشاوي",
    )) {
      val items = builder.search(query)

      assertThat(items.map { it.mediaId }).containsExactly("sura_2_3")
      assertThat(items.single().mediaMetadata.subtitle.toString()).isEqualTo("Minshawi Murattal")
      assertThat(builder.resolveForPlayback(searchRequest(query))?.mediaId).isEqualTo("sura_2_3")
    }
  }

  @Test
  @Config(qualifiers = "ru")
  fun `combined searches match current locale names`() = runTest {
    qaris = listOf(qaris[2].copy(nameResource = AudioR.string.qari_minshawi_murattal_gapless))

    val query = "Бакара by Миншави"
    assertThat(builder.search(query).map { it.mediaId }).containsExactly("sura_2_3")
    assertThat(builder.resolveForPlayback(searchRequest(query))?.mediaId).isEqualTo("sura_2_3")
  }

  @Test
  fun `combined voice searches prefer exact suras while browsing keeps partial matches`() = runTest {
    for ((query, exactSura, firstPartialSura) in listOf(
      Triple("Qaf by cut", 50, 46),
      Triple("An-Nas by cut", 114, 110),
      Triple("سورة ق بصوت cut", 50, 2),
    )) {
      assertThat(builder.resolveForPlayback(searchRequest(query))?.mediaId)
        .isEqualTo("sura_${exactSura}_3")
      assertThat(builder.search(query).first().mediaId).isEqualTo("sura_${firstPartialSura}_3")
    }
  }

  @Test
  fun `combined searches keep catalog order and choose recents only among matching reciters`() = runTest {
    qaris = listOf(
      qaris[0].copy(nameResource = AudioR.string.qari_abdulbaset_gapless),
      qaris[1],
      qaris[2].copy(nameResource = AudioR.string.qari_abdulbaset_mujawwad_gapless),
      qaris[3].copy(nameResource = AudioR.string.qari_abdulbaset),
    )
    recentQariManager.recordQari(3, 36)
    recentQariManager.recordQari(2, 18)

    val query = "baqar by abd al basit"
    assertThat(builder.search(query).map { it.mediaId })
      .containsExactly("sura_2_1", "sura_2_3").inOrder()
    assertThat(builder.resolveForPlayback(searchRequest(query))?.mediaId).isEqualTo("sura_2_3")
  }

  @Test
  fun `combined requests with an unmatched or missing side never fall back`() = runTest {
    recentQariManager.recordQari(3, 36)
    for (query in listOf(
      "baqarah by nobody", "unknown by cut", "by cut", "baqarah by", "by",
      "baqarah by !!!", "surah by cut", "البقرة بصوت مجهول",
    )) {
      assertThat(builder.search(query)).isEmpty()
      assertThat(builder.resolveForPlayback(searchRequest(query))).isNull()
    }

    qaris = listOf(qaris[0], qaris[3].copy(nameResource = AudioR.string.qari_minshawi_murattal_gapless))
    assertThat(builder.search("baqarah by minshawi")).isEmpty()
    assertThat(builder.resolveForPlayback(searchRequest("baqarah by minshawi"))).isNull()
  }

  @Test
  fun `structured title and artist resolve through Media3 metadata and legacy extras`() = runTest {
    recentQariManager.recordQari(1, 18)
    val metadataRequest = MediaItem.Builder()
      .setMediaMetadata(MediaMetadata.Builder().setTitle("Surah Qaf").setArtist("cut").build())
      .build()
    val legacyRequest = searchRequest("unparsed voice phrase", Bundle().apply {
      putString(MediaStore.EXTRA_MEDIA_TITLE, "سورة ق")
      putString(MediaStore.EXTRA_MEDIA_ARTIST, "cut")
    })

    for (request in listOf(metadataRequest, legacyRequest)) {
      assertThat(builder.resolveForPlayback(request)?.mediaId).isEqualTo("sura_50_3")
    }
  }

  @Test
  fun `structured single fields retain sura and reciter playback behavior`() = runTest {
    fixture.currentQariManager.setCurrentQari(2)
    val titleRequest = MediaItem.Builder()
      .setMediaMetadata(MediaMetadata.Builder().setTitle("Qaf").build()).build()
    assertThat(builder.resolveForPlayback(titleRequest)?.mediaId).isEqualTo("sura_50_2")

    recentQariManager.recordQari(3, 36)
    val artistRequest = searchRequest("", Bundle().apply {
      putString(MediaStore.EXTRA_MEDIA_ARTIST, "cut")
    })
    assertThat(builder.resolveForPlayback(artistRequest)?.mediaId).isEqualTo("sura_36_3")
  }

  @Test
  fun `structured fields override parsed fields and fill missing fields from the query`() = runTest {
    val extras = Bundle().apply { putString(MediaStore.EXTRA_MEDIA_TITLE, "An-Nas") }
    val request = searchRequest("baqarah by cut", extras).buildUpon()
      .setMediaMetadata(MediaMetadata.Builder().setTitle("Qaf").build()).build()

    assertThat(builder.resolveForPlayback(request)?.mediaId).isEqualTo("sura_50_3")
    val explicitId = request.buildUpon().setMediaId("sura_18_2").build()
    assertThat(builder.resolveForPlayback(explicitId)?.mediaId).isEqualTo("sura_18_2")
  }

  @Test
  fun `unmatched structured fields are not replaced by parsed or recent selections`() = runTest {
    recentQariManager.recordQari(3, 36)
    for ((title, artist) in listOf("baqarah" to "unknown", "unknown" to "cut", "!!!" to "cut")) {
      val request = searchRequest("baqarah by copy", Bundle().apply {
        putString(MediaStore.EXTRA_MEDIA_TITLE, title)
        putString(MediaStore.EXTRA_MEDIA_ARTIST, artist)
      })
      assertThat(builder.resolveForPlayback(request)).isNull()
    }
  }

  @Test
  fun `partial artist metadata preserves the sura in the query`() = runTest {
    recentQariManager.recordQari(3, 36)
    for (query in listOf("baqarah", "Surah al baqarah", "سورة البقرة")) {
      val legacyRequest = searchRequest(query, Bundle().apply {
        putString(MediaStore.EXTRA_MEDIA_ARTIST, "cut")
      })
      val metadataRequest = searchRequest(query).buildUpon()
        .setMediaMetadata(MediaMetadata.Builder().setArtist("cut").build()).build()

      for (request in listOf(legacyRequest, metadataRequest)) {
        assertThat(builder.resolveForPlayback(request)?.mediaId).isEqualTo("sura_2_3")
      }
    }
  }

  @Test
  @Config(qualifiers = "ru")
  fun `exact sura queries take precedence over repeated artist hints`() = runTest {
    qaris = listOf(qaris[0], qaris[2].copy(nameResource = AudioR.string.qari_minshawi_murattal_gapless))
    recentQariManager.recordQari(3, 36)
    recentQariManager.recordQari(1, 18)

    for (query in listOf("Мухаммад", " МУХАММАД ")) {
      assertThat(builder.resolveForPlayback(searchRequest(query))?.mediaId).isEqualTo("sura_47_1")
      for (artist in listOf("Minshawi", "Миншави")) {
        val legacyRequest = searchRequest(query, Bundle().apply {
          putString(MediaStore.EXTRA_MEDIA_ARTIST, artist)
        })
        val metadataRequest = searchRequest(query).buildUpon()
          .setMediaMetadata(MediaMetadata.Builder().setArtist(artist).build()).build()

        for (request in listOf(legacyRequest, metadataRequest)) {
          assertThat(builder.resolveForPlayback(request)?.mediaId).isEqualTo("sura_47_3")
        }
      }
    }
  }

  @Test
  @Config(qualifiers = "ru")
  fun `repeated artist hints remain reciter requests without an exact sura match`() = runTest {
    qaris = listOf(qaris[0], qaris[2].copy(nameResource = AudioR.string.qari_minshawi_murattal_gapless))
    recentQariManager.recordQari(3, 36)
    recentQariManager.recordQari(1, 18)

    for (query in listOf("Мух", "Мухаммад Сиддик аль-Миншави")) {
      val legacyRequest = searchRequest(query, Bundle().apply {
        putString(MediaStore.EXTRA_MEDIA_ARTIST, "Minshawi")
      })
      val metadataRequest = searchRequest(query).buildUpon()
        .setMediaMetadata(MediaMetadata.Builder().setArtist("Minshawi").build()).build()

      for (request in listOf(legacyRequest, metadataRequest)) {
        assertThat(builder.resolveForPlayback(request)?.mediaId).isEqualTo("sura_36_3")
      }
    }
  }

  @Test
  fun `partial title metadata preserves the reciter in the query`() = runTest {
    fixture.currentQariManager.setCurrentQari(2)
    val legacyRequest = searchRequest("cut", Bundle().apply {
      putString(MediaStore.EXTRA_MEDIA_TITLE, "Qaf")
    })
    val metadataRequest = searchRequest("cut").buildUpon()
      .setMediaMetadata(MediaMetadata.Builder().setTitle("Qaf").build()).build()

    for (request in listOf(legacyRequest, metadataRequest)) {
      assertThat(builder.resolveForPlayback(request)?.mediaId).isEqualTo("sura_50_3")
    }
  }

  @Test
  fun `normalized repetitions of a partial hint remain single field requests`() = runTest {
    fixture.currentQariManager.setCurrentQari(2)
    val titleRequest = searchRequest(" QĀF ", Bundle().apply {
      putString(MediaStore.EXTRA_MEDIA_TITLE, "Qaf")
    })
    assertThat(builder.resolveForPlayback(titleRequest)?.mediaId).isEqualTo("sura_50_2")

    recentQariManager.recordQari(3, 36)
    val artistRequest = searchRequest(" CUT ", Bundle().apply {
      putString(MediaStore.EXTRA_MEDIA_ARTIST, "cut")
    })
    assertThat(builder.resolveForPlayback(artistRequest)?.mediaId).isEqualTo("sura_36_3")
  }

  @Test
  fun `queries partially repeating title hints remain sura requests`() = runTest {
    fixture.currentQariManager.setCurrentQari(2)
    for (query in listOf("baqarah", " BĀQAR ")) {
      val legacyRequest = searchRequest(query, Bundle().apply {
        putString(MediaStore.EXTRA_MEDIA_TITLE, "Al-Baqarah")
      })
      val metadataRequest = searchRequest(query).buildUpon()
        .setMediaMetadata(MediaMetadata.Builder().setTitle("Al-Baqarah").build()).build()

      for (request in listOf(legacyRequest, metadataRequest)) {
        assertThat(builder.resolveForPlayback(request)?.mediaId).isEqualTo("sura_2_2")
      }
    }
  }

  @Test
  fun `queries partially repeating artist hints remain reciter requests`() = runTest {
    qaris = listOf(qaris[0], qaris[2].copy(nameResource = AudioR.string.qari_minshawi_murattal_gapless))
    recentQariManager.recordQari(3, 36)
    recentQariManager.recordQari(1, 18)
    for (query in listOf("Minshawi", " MÍNSHĀWI ")) {
      val legacyRequest = searchRequest(query, Bundle().apply {
        putString(MediaStore.EXTRA_MEDIA_ARTIST, "Minshawi Murattal")
      })
      val metadataRequest = searchRequest(query).buildUpon()
        .setMediaMetadata(MediaMetadata.Builder().setArtist("Minshawi Murattal").build()).build()

      for (request in listOf(legacyRequest, metadataRequest)) {
        assertThat(builder.resolveForPlayback(request)?.mediaId).isEqualTo("sura_36_3")
      }
    }
  }

  @Test
  fun `fuller sura queries repeat shorter title hints`() = runTest {
    fixture.currentQariManager.setCurrentQari(2)
    val legacyRequest = searchRequest("Al-Baqarah", Bundle().apply {
      putString(MediaStore.EXTRA_MEDIA_TITLE, "Baqarah")
    })
    val metadataRequest = searchRequest("Al-Baqarah").buildUpon()
      .setMediaMetadata(MediaMetadata.Builder().setTitle("Baqarah").build()).build()

    for (request in listOf(legacyRequest, metadataRequest)) {
      assertThat(builder.resolveForPlayback(request)?.mediaId).isEqualTo("sura_2_2")
    }
  }

  @Test
  fun `fuller reciter queries repeat shorter artist hints`() = runTest {
    qaris = listOf(qaris[0], qaris[2].copy(nameResource = AudioR.string.qari_minshawi_murattal_gapless))
    recentQariManager.recordQari(3, 36)
    recentQariManager.recordQari(1, 18)
    val legacyRequest = searchRequest("Minshawi Murattal", Bundle().apply {
      putString(MediaStore.EXTRA_MEDIA_ARTIST, "Minshawi")
    })
    val metadataRequest = searchRequest("Minshawi Murattal").buildUpon()
      .setMediaMetadata(MediaMetadata.Builder().setArtist("Minshawi").build()).build()

    for (request in listOf(legacyRequest, metadataRequest)) {
      assertThat(builder.resolveForPlayback(request)?.mediaId).isEqualTo("sura_36_3")
    }
  }

  @Test
  @Config(qualifiers = "ru")
  fun `localized sura names repeat title hints for the same sura`() = runTest {
    fixture.currentQariManager.setCurrentQari(2)
    for ((query, title) in listOf(
      "البقرة" to "Al-Baqarah",
      "Al-Baqarah" to "البقرة",
      "Бакара" to "Al-Baqarah",
      "Al-Baqarah" to "Бакара",
    )) {
      val legacyRequest = searchRequest(query, Bundle().apply {
        putString(MediaStore.EXTRA_MEDIA_TITLE, title)
      })
      val metadataRequest = searchRequest(query).buildUpon()
        .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build()).build()

      for (request in listOf(legacyRequest, metadataRequest)) {
        assertThat(builder.resolveForPlayback(request)?.mediaId).isEqualTo("sura_2_2")
      }
    }
  }

  @Test
  @Config(qualifiers = "ru")
  fun `localized reciter names repeat artist hints for the same reciter`() = runTest {
    qaris = listOf(qaris[0], qaris[2].copy(nameResource = AudioR.string.qari_minshawi_murattal_gapless))
    recentQariManager.recordQari(3, 36)
    recentQariManager.recordQari(1, 18)
    for ((query, artist) in listOf(
      "المنشاوي" to "Minshawi",
      "Minshawi" to "المنشاوي",
      "Миншави" to "Minshawi",
      "Minshawi" to "Миншави",
    )) {
      val legacyRequest = searchRequest(query, Bundle().apply {
        putString(MediaStore.EXTRA_MEDIA_ARTIST, artist)
      })
      val metadataRequest = searchRequest(query).buildUpon()
        .setMediaMetadata(MediaMetadata.Builder().setArtist(artist).build()).build()

      for (request in listOf(legacyRequest, metadataRequest)) {
        assertThat(builder.resolveForPlayback(request)?.mediaId).isEqualTo("sura_36_3")
      }
    }
  }

  @Test
  fun `different exact sura names do not repeat title hints despite overlapping text`() = runTest {
    recentQariManager.recordQari(3, 36)
    for ((query, title) in listOf("Al-Ahqaf" to "Qaf", "An-Nasr" to "An-Nas", "Qaf" to "Al-Ahqaf")) {
      val legacyRequest = searchRequest(query, Bundle().apply {
        putString(MediaStore.EXTRA_MEDIA_TITLE, title)
      })
      val metadataRequest = searchRequest(query).buildUpon()
        .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build()).build()

      for (request in listOf(legacyRequest, metadataRequest)) {
        assertThat(builder.resolveForPlayback(request)).isNull()
      }
    }
  }

  @Test
  fun `unmatched query text with partial metadata does not fall back`() = runTest {
    recentQariManager.recordQari(3, 36)
    for (query in listOf("unknown", "!!!")) {
      for ((key, name) in listOf(MediaStore.EXTRA_MEDIA_TITLE to "Qaf", MediaStore.EXTRA_MEDIA_ARTIST to "cut")) {
        val request = searchRequest(query, Bundle().apply { putString(key, name) })
        assertThat(builder.resolveForPlayback(request)).isNull()
      }
    }
  }

  @Test
  fun `standalone sura prefixes work in browsing and voice with exact voice preference`() = runTest {
    fixture.currentQariManager.setCurrentQari(2)
    for ((query, name, sura) in listOf(
      Triple("Surah Qaf", "Qaf", 50),
      Triple("  SURA QĀF  ", "Qaf", 50),
      Triple("سورة البقرة", "البقرة", 2),
      Triple("سوره البقره", "البقرة", 2),
      Triple("سُورَة قٓ", "ق", 50),
    )) {
      assertThat(builder.search(query).map { it.mediaId })
        .containsExactlyElementsIn(builder.search(name).filter { it.mediaMetadata.isPlayable == true }.map { it.mediaId })
        .inOrder()
      assertThat(builder.resolveForPlayback(searchRequest(query))?.mediaId).isEqualTo("sura_${sura}_2")
    }
  }

  @Test
  fun `empty or unmatched prefixed suras never fall back to reciters or recent playback`() = runTest {
    recentQariManager.recordQari(3, 36)
    for (query in listOf("surah", "سورة", "Surah unknown", "Surah cut", "سورة !!!")) {
      assertThat(builder.search(query)).isEmpty()
      assertThat(builder.resolveForPlayback(searchRequest(query))).isNull()
    }
  }

  @Test
  @Config(qualifiers = "tr")
  fun `Turkish Shura searches preserve the localized sura name`() = runTest {
    fixture.currentQariManager.setCurrentQari(2)
    for (query in listOf("Şûrâ", "ŞÛRÂ", "Surah Şûrâ")) {
      assertThat(builder.search(query).map { it.mediaId })
        .containsExactly("sura_42_1", "sura_42_2", "sura_42_3").inOrder()
      assertThat(builder.resolveForPlayback(searchRequest(query))?.mediaId).isEqualTo("sura_42_2")
    }
  }

  @Test
  @Config(qualifiers = "tr")
  fun `Turkish Shura survives combined queries and title hints`() = runTest {
    val query = "Şûrâ by cut"
    assertThat(builder.search(query).map { it.mediaId }).containsExactly("sura_42_3")

    val legacyRequest = searchRequest("", Bundle().apply {
      putString(MediaStore.EXTRA_MEDIA_TITLE, "Şûrâ")
      putString(MediaStore.EXTRA_MEDIA_ARTIST, "cut")
    })
    val metadataRequest = MediaItem.Builder()
      .setMediaMetadata(MediaMetadata.Builder().setTitle("Şûrâ").setArtist("cut").build()).build()
    for (request in listOf(searchRequest(query), legacyRequest, metadataRequest)) {
      assertThat(builder.resolveForPlayback(request)?.mediaId).isEqualTo("sura_42_3")
    }
  }
}
