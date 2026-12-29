package com.scariflabs.horus.terminal

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class HorusMasterRequestCompletionTest {
  @Test
  fun completionCanBeClaimedOnlyOnce() {
    val completion = HorusMasterRequestCompletion()
    assertFalse(completion.isCompleted())
    assertTrue(completion.claim())
    assertTrue(completion.isCompleted())
    assertFalse(completion.claim())
  }

  @Test
  fun concurrentCallbacksHaveExactlyOneWinner() {
    val completion = HorusMasterRequestCompletion()
    val workers = 24
    val ready = CountDownLatch(workers)
    val start = CountDownLatch(1)
    val winners = AtomicInteger(0)
    val executor = Executors.newFixedThreadPool(workers)
    try {
      repeat(workers) {
        executor.execute {
          ready.countDown()
          start.await()
          if (completion.claim()) winners.incrementAndGet()
        }
      }
      assertTrue(ready.await(5, TimeUnit.SECONDS))
      start.countDown()
      executor.shutdown()
      assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS))
      assertTrue(completion.isCompleted())
      assertTrue(winners.get() == 1)
    } finally {
      executor.shutdownNow()
    }
  }
}
