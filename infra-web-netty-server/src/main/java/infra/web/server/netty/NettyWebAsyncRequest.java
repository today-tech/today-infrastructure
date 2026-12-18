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

package infra.web.server.netty;

import org.jspecify.annotations.Nullable;

import java.util.concurrent.TimeUnit;

import infra.logging.Logger;
import infra.logging.LoggerFactory;
import infra.util.Assert;
import infra.web.HttpExchangeHolder;
import infra.web.async.WebAsyncRequest;
import io.netty.channel.Channel;
import io.netty.util.concurrent.ScheduledFuture;

/**
 * Manages asynchronous request processing for a {@link NettyServerHttpExchange}.
 * The channel's event loop schedules timeouts. Application callbacks and
 * concurrent result handling run outside the I/O threads.
 *
 * @author <a href="https://github.com/TAKETODAY">Harry Yang</a>
 * @since 1.0
 */
public class NettyWebAsyncRequest extends WebAsyncRequest {

  private static final Logger log = LoggerFactory.getLogger(NettyWebAsyncRequest.class);

  private final NettyServerHttpExchange request;

  private final Channel channel;

  private volatile boolean asyncStarted;

  private @Nullable ScheduledFuture<?> timeoutFuture;

  NettyWebAsyncRequest(NettyServerHttpExchange request) {
    this.request = request;
    this.channel = request.channel;
  }

  /**
   * {@inheritDoc}
   * <p>A positive timeout is scheduled on the channel's event loop in
   * milliseconds. Neither {@code null} nor {@link java.time.Duration#ZERO}
   * schedules a timeout task for this request.
   */
  @Override
  public synchronized void startAsync() {
    Assert.state(!isAsyncComplete(), "Async processing has already completed");
    this.asyncStarted = true;
    if (timeout != null && !timeout.isZero()) {
      try {
        timeoutFuture = channel.eventLoop().schedule(this::checkTimeout, timeout.toMillis(), TimeUnit.MILLISECONDS);
      }
      catch (RuntimeException ex) {
        this.asyncStarted = false;
        throw ex;
      }
    }
  }

  void checkTimeout() {
    if (isAsyncStarted() && request.getTransportFailure() == null) {
      request.dispatchAsync(this::notifyTimeout);
    }
  }

  private void notifyTimeout() {
    if (!isAsyncStarted() || request.getTransportFailure() != null) {
      return;
    }
    var previous = HttpExchangeHolder.current();
    HttpExchangeHolder.set(request);
    try {
      log.debug("Async timeout, dispatch timeout events");
      dispatchEvent(timeoutHandlers);
    }
    finally {
      HttpExchangeHolder.set(previous);
    }
  }

  @Override
  public boolean isAsyncStarted() {
    return asyncStarted;
  }

  /**
   * {@inheritDoc}
   * <p>Only the first dispatch is processed. It cancels any scheduled timeout
   * before handing off the result and invokes completion handlers after the
   * dispatch attempt.
   *
   * @param concurrentResult the result of concurrent processing, possibly {@code null}
   */
  @Override
  public void dispatch(@Nullable Object concurrentResult) {
    if (!isAsyncComplete()) {
      request.dispatchAsync(() -> dispatchResult(concurrentResult));
    }
  }

  private void dispatchResult(@Nullable Object concurrentResult) {
    synchronized(this) {
      if (!claimCompletion()) {
        return;
      }
    }
    var previous = HttpExchangeHolder.current();
    HttpExchangeHolder.set(request);
    Throwable failure = request.getTransportFailure();
    try {
      if (failure == null) {
        request.dispatchConcurrentResult(concurrentResult);
      }
    }
    catch (Throwable ex) {
      failure = ex;
    }
    finally {
      try {
        finishDispatch(failure);
      }
      finally {
        HttpExchangeHolder.set(previous);
      }
    }
  }

  private void finishDispatch(@Nullable Throwable failure) {
    Throwable transportFailure = request.getTransportFailure();
    if (transportFailure != null) {
      finishAbort(transportFailure);
      return;
    }
    try {
      if (failure != null) {
        notifyError(failure);
        try {
          request.httpTrafficHandler.handleException(request, channel, failure);
        }
        finally {
          request.finishAbortedRequest(failure);
        }
      }
    }
    finally {
      notifyCompletion();
    }
  }

  @Override
  public void handleDisconnectedClient(Throwable failure) {
    request.abortResponse(failure);
  }

  /** Return whether the async lifecycle owns completion of this exchange. */
  boolean abort(Throwable failure) {
    synchronized(this) {
      if (!asyncStarted) {
        return isAsyncComplete();
      }
      if (!claimCompletion()) {
        return true;
      }
    }
    finishAbort(failure);
    return true;
  }

  private boolean claimCompletion() {
    if (!asyncCompleted.compareAndSet(false, true)) {
      return false;
    }
    this.asyncStarted = false;
    if (timeoutFuture != null) {
      timeoutFuture.cancel(false);
      timeoutFuture = null;
    }
    return true;
  }

  private void finishAbort(Throwable failure) {
    var previous = HttpExchangeHolder.current();
    HttpExchangeHolder.set(request);
    try {
      notifyError(failure);
      request.finishAbortedRequest(failure);
      notifyCompletion();
    }
    finally {
      HttpExchangeHolder.set(previous);
    }
  }

  private void notifyError(Throwable failure) {
    for (var handler : exceptionHandlers) {
      try {
        handler.accept(failure);
      }
      catch (Throwable ex) {
        if (ex != failure) {
          failure.addSuppressed(ex);
        }
      }
    }
  }

  private void notifyCompletion() {
    for (var handler : completionHandlers) {
      try {
        handler.run();
      }
      catch (Throwable ex) {
        log.warn("Async completion callback failed", ex);
      }
    }
  }

}
