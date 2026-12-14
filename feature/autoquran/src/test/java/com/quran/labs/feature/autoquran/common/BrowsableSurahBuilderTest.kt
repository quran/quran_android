package com.quran.labs.feature.autoquran.common

import androidx.media3.common.MediaItem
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
  @Config(qualifiers = "ru")
  fun `sura search matches current locale Arabic and English names`() = runTest {
    for (query in listOf("Бакара", "البقرة", "baqarah")) {
      assertThat(builder.search(query).map { it.mediaId })
        .containsExactly("sura_2_1", "sura_2_2", "sura_2_3").inOrder()
    }
  }

  @Test
  fun `reciter search still returns gapless folders beyond the browse limit`() = runTest {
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
}
