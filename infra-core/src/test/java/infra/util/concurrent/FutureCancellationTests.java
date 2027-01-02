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

package infra.util.concurrent;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FutureCancellationTests {

  private static final Executor direct = Runnable::run;

  @Test
  void cancellationNotifiesFailureAndCompletionButSkipsErrorCallbacks() {
    Promise<String> source = Future.forPromise(direct);
    var cause = new CancellationException("closed");
    List<String> calls = new ArrayList<>();
    source.onSuccessOrError(value -> calls.add("success"), ex -> calls.add("error"))
            .onError(ex -> calls.add("error"))
            .onError(CancellationException.class, ex -> calls.add("type"))
            .onError(ex -> true, ex -> calls.add("predicate"))
            .onFailure(ex -> calls.add(ex.getMessage()))
            .onCancelled(() -> calls.add("cancelled"))
            .onCompleted(f -> calls.add("completed"));

    source.setFailure(cause);

    assertThat(calls).containsExactly("closed", "cancelled", "completed");
    assertThat(source.isFailure()).isTrue();
    assertThat(source.isError()).isFalse();
    assertThat(source).isCancelled();
    assertThatThrownBy(() -> source.join(Duration.ZERO)).isSameAs(cause);
  }

  @Test
  void cancellationBypassesRecoveryBeforeAndAfterCompletion() {
    Promise<String> source = Future.forPromise(direct);
    var cause = new CancellationException("closed");
    Future<String> mapped = source.map(String::trim).onErrorReturn("fallback");
    Future<String> resumed = source.onErrorResume(ex -> Future.ok("fallback"));
    Future<String> view = source.withoutUpstreamCancellation();

    source.cancel(cause, true);

    for (Future<String> result : List.of(mapped, resumed, view, source.onErrorComplete(),
            source.onErrorReturn("fallback"), source.onErrorMap(ex -> new IllegalStateException()))) {
      assertThat(result).isCancelled();
      assertThat(result.getCause()).isSameAs(cause);
      assertThat(result.isError()).isFalse();
    }
    assertThat(mapped.switchIfCancelled("cancelled").join()).isEqualTo("cancelled");
  }

  @ParameterizedTest
  @ValueSource(booleans = { false, true })
  void cancellingDerivedFuturePreservesInterruptionRequestAndCause(boolean interrupt) throws Exception {
    CountDownLatch running = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    AtomicBoolean interrupted = new AtomicBoolean();
    ListenableFutureTask<Integer> source = Future.forFutureTask(() -> {
      running.countDown();
      try {
        release.await();
      }
      catch (InterruptedException ex) {
        interrupted.set(true);
      }
      return 1;
    }, direct);
    Future<String> result = source.map(String::valueOf).flatMap(value -> Future.ok(value));
    Thread thread = new Thread(source);
    thread.start();
    try {
      assertThat(running.await(5, TimeUnit.SECONDS)).isTrue();
      assertThat(result.cancel("stop", interrupt)).isTrue();
      assertThat(source).isCancelled();
      assertThat(source.getCause()).isSameAs(result.getCause()).hasMessage("stop");
    }
    finally {
      release.countDown();
      thread.join(5000);
    }
    assertThat(thread.isAlive()).isFalse();
    assertThat(interrupted.get()).isEqualTo(interrupt);
  }

  @Test
  void cancellationReachesTheCurrentInnerFuture() {
    Promise<String> inner = Future.forPromise(direct);
    Future<String> result = Future.ok(1, direct).flatMap(value -> inner);

    result.cancel("aborted");

    assertThat(inner).isCancelled();
    assertThat(inner.getCause()).isSameAs(result.getCause());
    assertThat(inner.wasInterruptRequested()).isFalse();
  }

  @Test
  void separateViewsIsolateCancellationAndTimeout() throws Exception {
    Promise<Integer> shared = Future.forPromise(direct);
    Future<Integer> first = shared.withoutUpstreamCancellation().map(i -> i + 1);
    Future<Integer> second = shared.withoutUpstreamCancellation().timeout(Duration.ZERO);
    Future<Integer> third = shared.withoutUpstreamCancellation().map(i -> i * 2);

    first.cancel(true);
    assertThat(second.await(5, TimeUnit.SECONDS)).isTrue();
    assertThat(second.getCause()).isInstanceOf(TimeoutException.class);
    assertThat(shared).isNotDone();
    assertThat(third).isNotDone();

    shared.setSuccess(21);
    assertThat(first).isCancelled();
    assertThat(third.executor()).isSameAs(direct);
    assertThat(third.getNow()).isEqualTo(42);
  }

  @Test
  void viewForwardsErrorsAndSuccessfulNullResults() {
    Promise<String> source = Future.forPromise(direct);
    Future<String> view = source.withoutUpstreamCancellation();
    var error = new IllegalStateException();
    source.setFailure(error);
    assertThat(view.isError()).isTrue();
    assertThat(view.getCause()).isSameAs(error);
    assertThat(Future.ok(null, direct).withoutUpstreamCancellation().isSuccess()).isTrue();
  }

  @Test
  void cancellingBeforeQueuedNotificationsSkipsUserCode() {
    var queue = new ArrayDeque<Runnable>();
    Promise<String> source = Future.forPromise(queue::add);
    List<String> calls = new ArrayList<>();
    Future<Boolean> mapped = source.map(calls::add);
    Future<Boolean> flatMapped = source.flatMap(value -> Future.ok(calls.add(value)));
    source.setSuccess("value");
    mapped.cancel();
    flatMapped.cancel();

    while (!queue.isEmpty()) {
      queue.remove().run();
    }
    assertThat(calls).isEmpty();
  }

  @Test
  void cancelledStageRetainsCancellationThroughAdaptationAndRecovery() {
    var stage = new CompletableFuture<String>();
    Future<String> result = Future.fromCompletionStage(stage, direct).onErrorReturn("fallback");
    stage.cancel(false);

    assertThat(result).isCancelled();
    assertThat(result.getCause()).isInstanceOf(CancellationException.class);
    assertThat(Future.fromCompletionStage(stage, direct)).isCancelled();
  }

  @ParameterizedTest
  @ValueSource(booleans = { false, true })
  void cancellingAdaptedFuturePassesInterruptionRequestToStage(boolean interrupt) {
    AtomicReference<Boolean> request = new AtomicReference<>();
    var stage = new CompletableFuture<String>() {
      @Override
      public boolean cancel(boolean mayInterruptIfRunning) {
        request.set(mayInterruptIfRunning);
        return super.cancel(mayInterruptIfRunning);
      }
    };
    Future.fromCompletionStage(stage, direct).cancel(interrupt);
    assertThat(request).hasValue(interrupt);
    assertThat(stage).isCancelled();
  }

}
