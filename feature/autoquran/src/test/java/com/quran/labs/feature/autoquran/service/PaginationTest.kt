package com.quran.labs.feature.autoquran.service

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PaginationTest {

  @Test
  fun `expanded results are delivered in bounded pages without omissions or duplicates`() {
    val results = (0 until 128).toList()

    val pages = (0..2).map { results.page(it, 50) }

    assertThat(pages.map { it.size }).containsExactly(50, 50, 28).inOrder()
    assertThat(pages.flatten()).containsExactlyElementsIn(results).inOrder()
    assertThat(results.page(3, 50)).isEmpty()
  }

  @Test
  fun `page starting at the result count is empty`() {
    assertThat((0 until 100).toList().page(2, 50)).isEmpty()
    assertThat(emptyList<Int>().page(0, 50)).isEmpty()
  }

  @Test
  fun `unbounded first page returns all results`() {
    val results = (0 until 128).toList()

    assertThat(results.page(0, Int.MAX_VALUE)).containsExactlyElementsIn(results).inOrder()
  }

  @Test
  fun `large page offsets do not overflow into earlier results`() {
    val results = (0 until 128).toList()

    assertThat(results.page(2, Int.MAX_VALUE)).isEmpty()
    assertThat(results.page(Int.MAX_VALUE, Int.MAX_VALUE)).isEmpty()
  }
}
