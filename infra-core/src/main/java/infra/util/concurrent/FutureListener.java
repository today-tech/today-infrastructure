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

import org.jspecify.annotations.Nullable;

import java.util.EventListener;

import infra.util.Assert;

/**
 * A listener that is notified when a {@link Future} operation completes.
 * <p>
 * This functional interface allows for asynchronous handling of future completion events,
 * regardless of whether the operation succeeded, failed, or was cancelled.
 *
 * @param <F> the type of the future this listener is associated with
 * @author <a href="https://github.com/TAKETODAY">海子 Yang</a>
 * @since 1.0
 */
@FunctionalInterface
public interface FutureListener<F extends Future<?>> extends EventListener {

  /**
   * Invoked when the operation associated with the {@link Future} has been completed.
   * <p>
   * This method is called regardless of whether the future completed successfully,
   * failed, or was cancelled. Implementations should check the state of the future
   * using methods such as {@link Future#isSuccess()}, {@link Future#isError()},
   * or {@link Future#isCancelled()} to determine the outcome.
   *
   * @param completed the source {@link Future} which triggered this callback
   * @throws Throwable if an error occurs during the execution of this listener
   */
  void operationComplete(F completed) throws Throwable;

  // Static Factory Methods

  /**
   * Creates a {@link FutureListener} from a {@link FutureContextListener} and a context object.
   *
   * @param listener the context listener to adapt, must not be null
   * @param context the context object to pass to the listener, may be null
   * @param <V> the result type of the future
   * @param <F> the future type
   * @param <C> the context type
   * @return a new {@link FutureListener} that delegates to the provided context listener
   * @throws IllegalArgumentException if the listener is null
   */
  static <V extends @Nullable Object, F extends Future<V>, C extends @Nullable Object> FutureListener<F> fromContextListener(FutureContextListener<F, C> listener, C context) {
    Assert.notNull(listener, "listener is required");
    return future -> listener.operationComplete(future, context);
  }

  /**
   * Create a listener for successful results and errors. Neither callback
   * is invoked on cancellation.
   *
   * @param onSuccess the callback to invoke on success, must not be null
   * @param onError the callback to invoke on error, may be null
   * @param <V> the result type of the future
   * @param <F> the type of the future
   * @return a new {@link FutureListener} that delegates to the provided callbacks
   * @throws IllegalArgumentException if the onSuccess callback is null
   * @see Future#onSuccessOrError(SuccessCallback, FailureCallback)
   */
  static <V extends @Nullable Object, F extends Future<V>> FutureListener<F> of(SuccessCallback<V> onSuccess, @Nullable FailureCallback onError) {
    Assert.notNull(onSuccess, "successCallback is required");
    return future -> {
      if (future.isSuccess()) {
        onSuccess.onSuccess(future.getNow());
      }
      else if (onError != null) {
        notifyError(future, onError);
      }
    };
  }

  /**
   * Create a listener for errors, excluding cancellation.
   * @param errorCallback the callback to invoke on error
   * @see Future#isError()
   */
  static <V extends @Nullable Object, F extends Future<V>> FutureListener<F> forError(FailureCallback errorCallback) {
    Assert.notNull(errorCallback, "errorCallback is required");
    return future -> notifyError(future, errorCallback);
  }

  /**
   * Create a listener for both errors and cancellations.
   * @param failureCallback the callback to receive the failure cause
   * @see Future#isFailure()
   */
  static <V extends @Nullable Object, F extends Future<V>> FutureListener<F> forFailure(FailureCallback failureCallback) {
    Assert.notNull(failureCallback, "failureCallback is required");
    return future -> {
      Throwable cause = future.getCause();
      if (cause != null) {
        failureCallback.onFailure(cause);
      }
    };
  }

  private static void notifyError(Future<?> future, FailureCallback errorCallback) throws Throwable {
    if (future.isError()) {
      Throwable cause = future.getCause();
      if (cause != null) {
        errorCallback.onFailure(cause);
      }
    }
  }

}
