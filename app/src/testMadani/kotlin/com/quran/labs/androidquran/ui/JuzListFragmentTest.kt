package com.quran.labs.androidquran.ui

import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import com.google.common.truth.Truth.assertThat
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.ui.fragment.JuzListFragment
import com.quran.labs.androidquran.ui.helpers.QuranListAdapter
import com.quran.labs.androidquran.ui.util.TypefaceManager
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class JuzListFragmentTest {
  @Test
  fun `the Juz list shows Uthmani prefixes without quarter signs in the mushaf font`() {
    ActivityScenario.launch(QuranActivity::class.java).use { scenario ->
      scenario.onActivity { activity ->
        val fragment = activity.supportFragmentManager.fragments
          .filterIsInstance<JuzListFragment>().single()
        val prefixes = activity.resources.getStringArray(R.array.quarter_prefix_array)
        assertThat(prefixes).hasLength(fragment.quranInfo.quarters.size)
        assertThat(prefixes.first()).isEqualTo("بِسۡمِ ٱللَّهِ ٱلرَّحۡمَٰنِ ٱلرَّحِيمِ")
        prefixes.forEach { prefix ->
          assertThat(prefix.trim()).isNotEmpty()
          assertThat(prefix).doesNotContain("\u06DE")
        }

        val list = fragment.requireView().findViewById<RecyclerView>(R.id.recycler_view)
        val adapter = list.adapter as QuranListAdapter
        val holder = adapter.onCreateViewHolder(list, adapter.getItemViewType(1)) as QuranListAdapter.HeaderHolder
        adapter.onBindViewHolder(holder, 1)
        assertThat(holder.title.text.toString()).isEqualTo("${prefixes.first()}...")
        assertThat(holder.title.typeface)
          .isSameInstanceAs(TypefaceManager.getUthmaniTypeface(activity))
      }
    }
  }
}
