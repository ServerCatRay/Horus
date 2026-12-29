package com.scariflabs.horus.terminal

import java.util.concurrent.atomic.AtomicBoolean

/**
 * One-shot completion guard shared by every asynchronous HORUS-MASTER callback.
 * A request may be completed by exactly one success, cancellation, or failure path.
 */
internal class HorusMasterRequestCompletion {
  private val completed = AtomicBoolean(false)

  fun claim(): Boolean = completed.compareAndSet(false, true)

  fun isCompleted(): Boolean = completed.get()
}
