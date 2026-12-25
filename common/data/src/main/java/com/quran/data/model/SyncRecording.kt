package com.quran.data.model

/**
 * Metadata for one private recording. [owner] is a session fingerprint, never a user ID.
 * Stopping capture leaves [startedAtMillis] unchanged so it cannot extend retention.
 */
data class SyncRecording(
  val id: String,
  val owner: String,
  val startedAtMillis: Long,
  val stopped: Boolean = false
)
