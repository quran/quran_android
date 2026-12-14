package com.quran.labs.feature.autoquran.service

import android.os.Bundle
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionError
import com.google.common.truth.Truth.assertThat
import com.google.common.util.concurrent.ListenableFuture
import com.quran.labs.feature.autoquran.common.AutoQuranTestFixture
import com.quran.labs.feature.autoquran.common.BrowsableSurahBuilder
import com.quran.labs.feature.autoquran.common.searchRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import timber.log.Timber
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class QuranCallbackCancellationTest {
  private val dispatcher = StandardTestDispatcher()
  private val scope = CoroutineScope(SupervisorJob() + dispatcher)
  private val failures = ConcurrentLinkedQueue<String>()
  private val logTree = object : Timber.Tree() {
    override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
      if (priority >= Log.WARN) failures.add(message)
    }
  }
  private lateinit var fixture: AutoQuranTestFixture
  private lateinit var callback: MediaLibrarySession.Callback
  private lateinit var player: ExoPlayer
  private lateinit var session: MediaLibrarySession
  private lateinit var controller: MediaSession.ControllerInfo

  @Before
  fun setUp() {
    val context = RuntimeEnvironment.getApplication()
    fixture = AutoQuranTestFixture(context)
    val service = QuranBrowsableAudioPlaybackService().apply {
      surahBuilder = fixture.builder
    }
    callback = service.QuranServiceCallback(scope)
    player = ExoPlayer.Builder(context).build()
    session = MediaLibrarySession.Builder(context, player, callback).build()
    controller = MediaSession.ControllerInfo.createTestOnlyControllerInfo(
      context.packageName, 0, 0, 0, 0, true, Bundle.EMPTY, true
    )
    Timber.plant(logTree)
  }

  @After
  fun tearDown() {
    scope.cancel()
    dispatcher.scheduler.runCurrent()
    Timber.uproot(logTree)
    session.release()
    player.release()
  }

  @Test
  fun `callbacks cancel their futures when the scope is already cancelled`() {
    scope.cancel()

    val futures = requestAll()
    dispatcher.scheduler.runCurrent()

    assertCancelled(futures)
  }

  @Test
  fun `cancelling the scope before dispatch cancels every pending future`() {
    val futures = requestAll()
    assertThat(futures.all { !it.isDone }).isTrue()

    scope.cancel()
    dispatcher.scheduler.runCurrent()

    assertCancelled(futures)
  }

  @Test
  fun `cancelling futures before dispatch cancels their coroutines`() {
    val futures = requestAll()
    val jobs = scope.coroutineContext.job.children.toList()

    futures.forEach { assertThat(it.cancel(false)).isTrue() }
    dispatcher.scheduler.runCurrent()

    assertCancelled(futures)
    assertThat(jobs).hasSize(futures.size)
    assertThat(jobs.all { it.isCancelled && it.isCompleted }).isTrue()
    assertThat(scope.isActive).isTrue()
  }

  @Test
  fun `cancelling the scope during execution cancels every future without logging failures`() =
    runTest(dispatcher) {
      assertCancellationDuringExecution { scope.cancel() }
    }

  @Test
  fun `cancelling futures during execution cancels their coroutines without logging failures`() =
    runTest(dispatcher) {
      assertCancellationDuringExecution { futures ->
        futures.forEach { assertThat(it.cancel(true)).isTrue() }
      }
      assertThat(scope.isActive).isTrue()
    }

  @Test
  fun `cancellation thrown by a lookup cancels futures without logging failures`() =
    runTest(dispatcher) {
      fixture.onGetQaris = { throw CancellationException("Lookup cancelled") }
      val futures = requestAll()

      scope.coroutineContext.job.children.toList().forEach { it.join() }

      assertCancelled(futures)
      assertThat(scope.isActive).isTrue()
    }

  @Test
  fun `ordinary failures still fail playback futures and return library errors`() =
    runTest(dispatcher) {
      val error = IllegalStateException("Lookup failed")
      fixture.onGetQaris = { throw error }
      val futures = requestAll()

      scope.coroutineContext.job.children.toList().forEach { it.join() }

      futures.take(3).forEach { future ->
        val cause = assertThrows(ExecutionException::class.java) {
          future.get(0, TimeUnit.SECONDS)
        }.cause
        assertThat(cause).isInstanceOf(IllegalStateException::class.java)
        assertThat(cause).hasMessageThat().isEqualTo(error.message)
      }
      futures.drop(3).forEach { future ->
        val result = future.get(0, TimeUnit.SECONDS) as LibraryResult<*>
        assertThat(result.resultCode).isEqualTo(SessionError.ERROR_UNKNOWN)
      }
      assertThat(scope.isActive).isTrue()
    }

  private suspend fun assertCancellationDuringExecution(
    cancel: (List<ListenableFuture<*>>) -> Unit,
  ) {
    val started = CountDownLatch(7)
    val release = CountDownLatch(1)
    fixture.onGetQaris = {
      started.countDown()
      check(release.await(5, TimeUnit.SECONDS)) { "Lookup was not released" }
    }
    val futures = requestAll()
    val jobs = scope.coroutineContext.job.children.toList()
    try {
      dispatcher.scheduler.runCurrent()
      assertThat(started.await(5, TimeUnit.SECONDS)).isTrue()
      assertThat(futures.all { !it.isDone }).isTrue()

      cancel(futures)
    } finally {
      release.countDown()
    }
    jobs.forEach { it.join() }

    assertCancelled(futures)
    assertThat(jobs.all { it.isCancelled && it.isCompleted }).isTrue()
  }

  private fun requestAll(): List<ListenableFuture<*>> {
    val items = listOf(searchRequest("baqarah"))
    return listOf(
      callback.onAddMediaItems(session, controller, items),
      callback.onSetMediaItems(session, controller, items, C.INDEX_UNSET, C.TIME_UNSET),
      callback.onSetMediaItems(session, controller, items + items, 1, 1234L),
      callback.onGetItem(session, controller, "sura_2_1"),
      callback.onGetChildren(session, controller, BrowsableSurahBuilder.QARI_ID, 0, 10, null),
      callback.onSearch(session, controller, "baqarah", null),
      callback.onGetSearchResult(session, controller, "baqarah", 0, 10, null),
    )
  }

  private fun assertCancelled(futures: List<ListenableFuture<*>>) {
    futures.forEach { future ->
      assertThat(future.isDone).isTrue()
      assertThat(future.isCancelled).isTrue()
      assertThrows(CancellationException::class.java) { future.get(0, TimeUnit.SECONDS) }
    }
    assertThat(failures).isEmpty()
  }
}
