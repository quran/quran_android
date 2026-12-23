package com.quran.mobile.feature.sync

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SyncLogStoreTest {
  @get:Rule val temporaryFolder = TemporaryFolder()

  private val directory get() = File(temporaryFolder.root, "logs")

  @Test fun `reads queued messages oldest first and evicts the oldest generation`() = runTest {
    val store = SyncLogStore(directory, fileSizeBytes = 7, fileCount = 3)
    // Two four-byte entries per generation.
    store.append("one")
    store.append("two")
    store.append("red")
    store.append("sky")
    store.append("sun")
    assertEquals("one\ntwo\nred\nsky\nsun\n", store.read())

    store.append("day")
    store.append("end")
    assertEquals("red\nsky\nsun\nday\nend\n", store.read())
    store.close()
  }

  @Test fun `close drains writes and reopening appends to the existing log`() = runTest {
    val first = SyncLogStore(directory, 1024, 2)
    first.append("before restart")
    first.close()
    first.append("late event")
    assertEquals("before restart\n", first.read())

    val second = SyncLogStore(directory, 1024, 2)
    assertEquals("before restart\n", second.read())
    second.append("after restart")
    assertEquals("before restart\nafter restart\n", second.read())
    second.close()
  }

  @Test fun `read clear and close follow queued appends on a shared dispatcher`() = runTest {
    val shared = Dispatchers.IO.limitedParallelism(1)
    val store = SyncLogStore(directory, 1024, 2, shared)
    withContext(shared) {
      store.append("first")
      assertEquals("first\n", store.read())
      store.append("old")
      assertTrue(store.clear())
      store.append("new")
      store.close()
    }
    assertEquals("new\n", store.read())
  }

  @Test fun `close in a cancelled finally block drains writes and releases the log`() = runTest {
    val store = SyncLogStore(directory, 1024, 2, StandardTestDispatcher(testScheduler))
    val owner = launch(start = CoroutineStart.UNDISPATCHED) {
      try {
        store.append("queued")
        awaitCancellation()
      } finally {
        store.close()
      }
    }
    owner.cancelAndJoin()
    store.append("late")
    assertEquals("queued\n", store.read())

    val reopened = SyncLogStore(directory, 1024, 2)
    reopened.append("reopened")
    reopened.close()
    assertEquals("queued\nreopened\n", reopened.read())
  }

  @Test fun `rotation preserves a large multiline message as written`() = runTest {
    val store = SyncLogStore(directory, 1024, 2)
    val message = "طلب\n" + "x".repeat(180_000) + "\n{0} & <end>"
    store.append(message)
    store.append("next")
    assertEquals("$message\nnext\n", store.read())
    store.close()
  }

  @Test fun `a stalled writer drops excess entries and accepts more after draining`() = runTest {
    val store = SyncLogStore(directory, 1024, 2, StandardTestDispatcher(testScheduler))
    repeat(300) { store.append("a") }
    store.append("overflow")
    assertEquals("a\n".repeat(300), store.read())

    store.append("next")
    store.close()
    assertTrue(store.read().endsWith("next\n"))
  }

  @Test fun `pending messages share a character budget and are never partially written`() = runTest {
    val store = SyncLogStore(directory, 4 * 1024 * 1024, 2, StandardTestDispatcher(testScheduler))
    val body = "x".repeat(1_100_000)
    store.append(body)
    store.append("y".repeat(body.length))
    store.append("tail")
    assertEquals("$body\ntail\n", store.read())

    store.append(body)
    store.close()
    assertTrue(store.read().endsWith("$body\n"))
  }

  @Test fun `clear removes active and rotated files before accepting new entries`() = runTest {
    val store = SyncLogStore(directory, 8, 3)
    store.append("old generation")
    store.append("active")
    assertTrue(store.clear())
    assertEquals("", store.read())
    store.append("new")
    store.close()
    assertEquals("new\n", store.read())
  }

  @Test fun `clear succeeds without creating a missing directory or its parents`() = runTest {
    val store = SyncLogStore(File(directory, "private"), 1024, 2)
    assertTrue(store.clear())
    assertFalse(directory.exists())
    store.close()
  }

  @Test fun `clear reports failure when the parent directory cannot be traversed`() = runTest {
    val logs = File(directory, "private")
    val store = SyncLogStore(logs, 1024, 2)
    assertTrue(logs.mkdirs())
    File(logs, "sync.log.0").writeText("private")
    assumeTrue(directory.setExecutable(false))
    try {
      assumeFalse(logs.exists()) // Privileged test runners can still traverse the parent.
      assertFalse(store.clear())
    } finally {
      assertTrue(directory.setExecutable(true))
    }
    assertEquals("private", store.read())
    assertTrue(store.clear())
    assertEquals("", store.read())
    store.close()
  }

  @Test fun `clear removes older and suffixed generations even after reducing the file count`() = runTest {
    val first = SyncLogStore(directory, 4, 3)
    first.append("one")
    first.append("two")
    first.close()
    assertTrue(File(directory, "sync.log.2").isFile)
    File(directory, "sync.log.0.1").writeText("private")
    File(directory, "sync.log.12.34").writeText("private")
    File(directory, "sync.log.0.bak").writeText("unrelated")

    val second = SyncLogStore(directory, 4, 2)
    assertTrue(second.clear())
    assertEquals(listOf("sync.log.0.bak"), directory.list()?.toList())
    second.close()
  }

  @Test fun `clear reports an undeletable generation and still deletes other logs`() = runTest {
    val store = SyncLogStore(directory, 1024, 2)
    val blocked = File(directory, "sync.log.3")
    assertTrue(blocked.mkdirs())
    File(blocked, "child").writeText("keep")
    val log = File(directory, "sync.log.0")
    log.writeText("private")
    assertFalse(store.clear())
    assertFalse(log.exists())
    store.close()
  }

  @Test fun `a failed owner change prevents reading or writing until cleanup succeeds`() = runTest {
    val store = SyncLogStore(directory, 1024, 2)
    store.selectOwner("first")
    store.append("old account")
    assertEquals("old account\n", store.read())
    val blocked = File(directory, "sync.log.1")
    assertTrue(blocked.mkdir())
    File(blocked, "child").writeText("keep")
    store.selectOwner("second")
    store.append("must not be written")
    assertEquals("", store.read())
    assertFalse(File(directory, "sync.log.0").exists())

    assertTrue(blocked.deleteRecursively())
    store.selectOwner("second")
    store.append("recovered")
    assertEquals("recovered\n", store.read())
    store.close()
  }

  @Test fun `the next append reopens the writer after a failed rotation`() = runTest {
    val store = SyncLogStore(directory, 8, 2)
    store.append("one")
    assertEquals("one\n", store.read())

    val moved = File(temporaryFolder.root, "moved")
    assertTrue(directory.renameTo(moved))
    store.append("two") // Reaches the rotation threshold while the directory is missing.
    assertEquals("", store.read())
    assertTrue(moved.renameTo(directory))

    store.append("recovered")
    assertTrue(store.read().endsWith("recovered\n"))
    store.close()
  }

  @Test fun `unavailable storage drops the event and retries on the next append`() = runTest {
    assertTrue(directory.createNewFile())
    val store = SyncLogStore(directory, 1024, 2)
    store.append("lost")
    assertEquals("", store.read())
    assertTrue(directory.delete())
    store.append("recovered")
    assertEquals("recovered\n", store.read())
    store.close()
  }
}
