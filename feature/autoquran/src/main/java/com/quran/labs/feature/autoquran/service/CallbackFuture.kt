package com.quran.labs.feature.autoquran.service

import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** Connects callback completion and cancellation even if the coroutine never starts. */
internal fun <T> CoroutineScope.callbackFuture(block: suspend () -> T): ListenableFuture<T> {
  val future = SettableFuture.create<T>()
  val job = launch {
    try {
      val value = block()
      ensureActive()
      future.set(value)
    } catch (error: CancellationException) {
      throw error
    } catch (error: Throwable) {
      future.setException(error)
    }
  }
  job.invokeOnCompletion { error ->
    if (error is CancellationException) {
      future.cancel(false)
    } else if (error != null) {
      future.setException(error)
    }
  }
  future.addListener({
    if (future.isCancelled) job.cancel()
  }, MoreExecutors.directExecutor())
  return future
}
