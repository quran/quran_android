package com.quran.labs.feature.autoquran.common

import com.google.common.truth.Truth.assertThat
import com.quran.data.model.audio.Qari
import com.quran.data.source.DisplaySize
import com.quran.data.source.MushafType
import com.quran.data.source.PageProvider
import com.quran.data.source.PageSizeCalculator
import com.quran.data.source.QuranDataSource
import com.quran.labs.androidquran.common.audio.model.QariItem
import com.quran.labs.androidquran.common.audio.util.AudioExtensionDecider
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

  private lateinit var recentQariManager: RecentQariManager
  private lateinit var builder: BrowsableSurahBuilder
  private lateinit var qaris: List<Qari>

  @Before
  fun setUp() {
    val context = RuntimeEnvironment.getApplication()
    recentQariManager = RecentQariManager(context)
    qaris = listOf(
      android.R.string.copy,
      android.R.string.paste,
      android.R.string.cut,
      android.R.string.copy,
    ).mapIndexed { index, nameResource ->
      val id = index + 1
      Qari(
        id = id,
        nameResource = nameResource,
        url = "https://example.com/$id/",
        path = "qari_$id",
        hasGaplessAlternative = false,
        db = if (id == 4) null else "gapless.sqlite",
      )
    }
    builder = BrowsableSurahBuilder(
      appContext = context,
      pageProvider = object : PageProvider {
        override fun getDataSource(): QuranDataSource = throw NotImplementedError()
        override fun getPageSizeCalculator(displaySize: DisplaySize): PageSizeCalculator =
          throw NotImplementedError()
        override fun getImageVersion(): Int = throw NotImplementedError()
        override fun mushafType(): MushafType = throw NotImplementedError()
        override fun getImagesBaseUrl(): String = throw NotImplementedError()
        override fun getImagesZipBaseUrl(): String = throw NotImplementedError()
        override fun getPatchBaseUrl(): String = throw NotImplementedError()
        override fun getAyahInfoBaseUrl(): String = throw NotImplementedError()
        override fun getDatabasesBaseUrl(): String = throw NotImplementedError()
        override fun getAudioDatabasesBaseUrl(): String = throw NotImplementedError()
        override fun getAudioDirectoryName(): String = throw NotImplementedError()
        override fun getDatabaseDirectoryName(): String = throw NotImplementedError()
        override fun getAyahInfoDirectoryName(): String = throw NotImplementedError()
        override fun getImagesDirectoryName(): String = throw NotImplementedError()
        override fun getPreviewTitle(): Int = throw NotImplementedError()
        override fun getPreviewDescription(): Int = throw NotImplementedError()
        override fun getQaris(): List<Qari> = qaris
        override fun getDefaultQariId(): Int = throw NotImplementedError()
      },
      audioExtensionDecider = object : AudioExtensionDecider {
        override fun audioExtensionForQari(qari: Qari): String = "mp3"
        override fun audioExtensionForQari(qariItem: QariItem): String = throw NotImplementedError()
        override fun allowedAudioExtensions(qari: Qari): List<String> = throw NotImplementedError()
        override fun allowedAudioExtensions(qariItem: QariItem): List<String> =
          throw NotImplementedError()
      },
      qariArtworkProvider = QariArtworkProvider(context),
      recentQariManager = recentQariManager,
    )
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
}
