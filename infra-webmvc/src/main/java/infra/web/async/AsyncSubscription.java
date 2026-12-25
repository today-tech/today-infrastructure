/*
 * Copyright 2017 - 2026 the TODAY authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package infra.web.async;

import org.jspecify.annotations.Nullable;
import org.reactivestreams.Subscription;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Tracks a subscription whose request can finish before {@code onSubscribe}.
 * Cancellation and upstream termination are mutually exclusive, and an
 * incoming subscription is cancelled if the request is already finished.
 *
 * @since 1.0
 */
public final class AsyncSubscription {

  private static final Object STOPPED = new Object();

  private final AtomicReference<@Nullable Object> current = new AtomicReference<>();

  /**
   * Request the initial demand from the first subscription, or cancel it
   * if it arrives after the request has stopped or after another subscription.
   *
   * @param subscription the incoming subscription
   * @param initialDemand the initial number of items to request
   */
  public void start(Subscription subscription, long initialDemand) {
    if (current.compareAndSet(null, subscription)) {
      request(initialDemand);
    }
    else {
      subscription.cancel();
    }
  }

  /**
   * Request more data while the subscription is active.
   *
   * @param count the number of items to request
   */
  public void request(long count) {
    if (current.get() instanceof Subscription subscription) {
      subscription.request(count);
    }
  }

  /**
   * @return whether the request or the upstream has stopped the subscription
   */
  public boolean isStopped() {
    return current.get() == STOPPED;
  }

  /**
   * Record completion or failure from the upstream, without cancelling it.
   *
   * @return whether this call stopped the subscription
   */
  public boolean complete() {
    return current.getAndSet(STOPPED) != STOPPED;
  }

  /**
   * Cancel the subscription, even if it has not yet been delivered.
   */
  public void cancel() {
    if (current.getAndSet(STOPPED) instanceof Subscription subscription) {
      subscription.cancel();
    }
  }

}
