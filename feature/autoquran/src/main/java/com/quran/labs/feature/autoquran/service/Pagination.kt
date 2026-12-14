package com.quran.labs.feature.autoquran.service

internal fun <T> List<T>.page(page: Int, pageSize: Int): List<T> {
  require(page >= 0)
  require(pageSize > 0)

  // Media3 also uses Int.MAX_VALUE for unbounded requests, so use Long for offsets.
  val start = page.toLong() * pageSize
  if (start >= size) return emptyList()
  val end = minOf(start + pageSize, size.toLong())
  return subList(start.toInt(), end.toInt())
}
