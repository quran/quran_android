package com.quran.mobile.feature.sync

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.logging.ErrorManager
import java.util.logging.FileHandler
import java.util.logging.Formatter
import java.util.logging.Level
import java.util.logging.LogRecord

/**
 * A rotating UTF-8 log. Give each store its own directory and close it before reopening.
 * Appends never wait for disk. A new message is dropped if it would push pending writes
 * above [MAX_PENDING_ENTRIES] or [MAX_PENDING_CHARS]. Reads, clears and close run behind
 * previously accepted writes.
 * A single entry can exceed [fileSizeBytes] because rotation happens after each complete entry.
 */
internal class SyncLogStore(
  private val directory: File,
  private val fileSizeBytes: Int,
  private val fileCount: Int,
  dispatcher: CoroutineDispatcher = Dispatchers.IO,
  private val fileName: String = "sync.log",
  private val separator: String = "\n"
) {
  init {
    require(fileSizeBytes > 0)
    // With one file, rotation discards the newest entry.
    require(fileCount >= 2)
  }

  private val io = dispatcher.limitedParallelism(1)
  private val writes = CoroutineScope(io)
  private var pendingEntries = 0
  private var pendingChars = 0
  private val files = List(fileCount) { File(directory, "$fileName.$it") }
  private val logName = Regex("""${Regex.escape(fileName)}\.\d+(?:\.\d+)?""")
  private var handler: FileHandler? = null
  private var writerFailed = false
  private var available = true

  /**
   * Queue the owner check between the previous and next owner's writes. If cleanup fails,
   * suppress reads and writes until the next successful check. A null owner retires the
   * current log and deletes its files before a new owner can write.
   */
  fun selectOwner(owner: String?) {
    writes.launch {
      available = false
      val marker = File(directory, "owner")
      try {
        if (owner == null || !marker.isFile || marker.readText() != owner) {
          // An interrupted or failed cleanup must not let a later launch trust these files.
          val removed = !marker.exists() || marker.delete()
          if (!clearFiles() || !removed || owner == null) return@launch
          directory.mkdirs()
          marker.writeText(owner)
        }
        available = true
      } catch (_: IOException) {
        // A later session or restart can retry.
      }
    }
  }

  @Synchronized
  fun append(message: String) {
    if (!writes.isActive) return
    val chars = message.length
    if (pendingEntries >= MAX_PENDING_ENTRIES || chars > MAX_PENDING_CHARS - pendingChars) return

    // Reserve space before launching so the dispatcher queue itself stays bounded.
    pendingEntries++
    pendingChars += chars
    writes.launch { write(message) }.invokeOnCompletion {
      synchronized(this) {
        pendingEntries--
        pendingChars -= chars
      }
    }
  }

  private fun write(message: String) {
    if (!available) return
    try {
      val writer = handler ?: openWriter().also { handler = it }
      writer.publish(LogRecord(Level.INFO, message))
    } catch (_: IOException) {
      writerFailed = true
    }
    if (writerFailed) closeWriter()
  }

  private fun openWriter(): FileHandler {
    directory.mkdirs()
    val pattern = File(directory, fileName).absolutePath
    return FileHandler(pattern, fileSizeBytes, fileCount, true).apply {
      // A failed rotation reports an error inside publish(). Close only after it returns.
      errorManager = object : ErrorManager() {
        override fun error(msg: String?, ex: Exception?, code: Int) {
          writerFailed = true
        }
      }
      encoding = "UTF-8"
      formatter = object : Formatter() {
        override fun format(record: LogRecord): String {
          val text = if (separator == "\n") record.message else record.message.replace(separator, "\n")
          return text + separator
        }
      }
    }
  }

  // withContext(io) can run inline ahead of queued writes when the caller already uses io.
  private suspend fun <T> afterWrites(block: () -> T): T = coroutineScope {
    async(io) { block() }.await()
  }

  private suspend fun forEachGeneration(consume: (String) -> Unit) = afterWrites {
    if (!available) return@afterWrites
    for (file in files.asReversed()) {
      if (!file.isFile) continue
      try {
        consume(file.readText())
      } catch (_: IOException) {
        // Keep the other generations available if one is unreadable.
      }
    }
  }

  suspend fun read(): String = buildString {
    forEachGeneration { append(it) }
  }

  /** Read one generation at a time, oldest first, so reports can bound the retained events. */
  suspend fun forEachEntry(consume: (String) -> Unit) = forEachGeneration { text ->
    text.splitToSequence(separator).filter { it.isNotEmpty() }.forEach(consume)
  }

  /**
   * Delete all generations, including old file counts and numeric suffixes added by FileHandler.
   * A missing directory counts as cleared. Returns false if access or deletion fails.
   */
  suspend fun clear(): Boolean = afterWrites { clearFiles() }

  private fun clearFiles(): Boolean {
    closeWriter()
    val logs = directory.listFiles { _, name -> logName.matches(name) }
      ?: return isConfirmedMissing(directory.absoluteFile)
    var cleared = true
    for (file in logs) {
      if (!file.delete()) cleared = false
    }
    return cleared
  }

  // exists() also returns false on access errors. Only a readable ancestor can confirm absence.
  private tailrec fun isConfirmedMissing(path: File): Boolean {
    val parent = path.parentFile ?: return false
    val names = parent.list() ?: return isConfirmedMissing(parent)
    return path.name !in names
  }

  /** Drain queued writes even if the caller was cancelled. Ignore later appends and allow reads. */
  suspend fun close() = withContext(NonCancellable) {
    afterWrites {
      writes.cancel()
      closeWriter()
    }
  }

  private fun closeWriter() {
    handler?.close()
    handler = null
    writerFailed = false
  }

  companion object {
    private const val MAX_PENDING_ENTRIES = 300
    private const val MAX_PENDING_CHARS = 2 * 1024 * 1024

    fun privateRecording(directory: File) = SyncLogStore(
      directory = directory,
      fileSizeBytes = 2 * 1024 * 1024,
      fileCount = 5,
      fileName = "sync-detail.log",
      // Stack traces and HTTP messages can span lines. Delimit complete events.
      separator = "\u001e\n"
    )
  }
}
