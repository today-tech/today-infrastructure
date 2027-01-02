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

import java.io.Serial;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.locks.LockSupport;

import infra.util.Assert;

/**
 * Abstract {@link Future} implementation which allow for cancellation.
 *
 * @param <V> Value type
 * @author <a href="https://github.com/TAKETODAY">Harry Yang</a>
 * @since 1.0
 */
public abstract class AbstractFuture<V extends @Nullable Object> extends Future<V> {

  protected static final int NEW = 0;
  protected static final int COMPLETING = 1;
  protected static final int NORMAL = 2;
  protected static final int EXCEPTIONAL = 3;
  protected static final int CANCELLED = 4;
  protected static final int INTERRUPTING = 5;
  protected static final int INTERRUPTED = 6;

  /**
   * The run state of this {@code Future}, initially {@link #NEW}. The run state
   * transitions to a terminal state only in methods {@link #trySuccess(Object)},
   * {@link #tryFailure(Throwable)}, and cancel. All transitions first move
   * through {@link #COMPLETING} (while the outcome or cancellation cause is
   * being set, and before the terminal state is published), and {@link #cancel
   * cancel(true)} additionally moves through {@link #INTERRUPTING} while
   * interrupting the runner. Transitions from these intermediate to final states
   * use cheaper ordered/lazy writes because values are unique and cannot be
   * further modified.
   *
   * <pre>
   * Possible state transitions:
   * NEW -> COMPLETING -> NORMAL
   * NEW -> COMPLETING -> EXCEPTIONAL
   * NEW -> COMPLETING -> CANCELLED
   * NEW -> COMPLETING -> INTERRUPTING -> INTERRUPTED
   * </pre>
   */
  protected volatile int state;

  /** Treiber stack of waiting threads */
  private volatile @Nullable Waiter waiters;

  /** The result to return or exception to throw from get() */
  private @Nullable Object result; // non-volatile, protected by state reads/writes

  /** One or more listeners. */
  private @Nullable Object listeners;

  /** The notification currently being submitted, guarded by this monitor. */
  private @Nullable NotifyTask submitting;

  /** The executor used to notify listeners once this future completes. */
  protected final Executor executor;

  /**
   * @param executor The {@link Executor} which is used to notify
   * the {@code Future} once it is complete.
   */
  protected AbstractFuture(@Nullable Executor executor) {
    this.executor = executor == null ? Future.defaultScheduler : executor;
    this.state = NEW;
  }

  @Override
  public boolean isSuccess() {
    return state == NORMAL;
  }

  @Override
  public boolean isFailure() {
    return state >= EXCEPTIONAL;
  }

  @Override
  public boolean isError() {
    return state == EXCEPTIONAL;
  }

  @Override
  public boolean isCancelled() {
    return state >= CANCELLED;
  }

  @Override
  public boolean isDone() {
    // COMPLETING reserves completion, but the outcome has not been published yet.
    return state > COMPLETING;
  }

  final boolean wasInterruptRequested() {
    return state >= INTERRUPTING;
  }

  protected final boolean isDoneForNotification() {
    // The cancellation cause is visible during INTERRUPTING. Defer callbacks
    // until the attempt to interrupt the running task has finished.
    int s = state;
    return s > COMPLETING && s != INTERRUPTING;
  }

  @Override
  public Executor executor() {
    return executor;
  }

  @Override
  public AbstractFuture<V> onCompleted(FutureListener<? extends Future<V>> listener) {
    Assert.notNull(listener, "listener is required");

    synchronized(this) {
      Object local = this.listeners;
      if (local instanceof FutureListeners ls) {
        ls.add(listener);
      }
      else if (local instanceof FutureListener<?> l) {
        this.listeners = new FutureListeners(l, listener);
      }
      else {
        this.listeners = listener;
      }
    }

    if (isDoneForNotification()) {
      notifyListeners();
    }

    return this;
  }

  @Override
  public boolean cancel(@Nullable Throwable cause, boolean mayInterruptIfRunning) {
    // Transition through COMPLETING (like trySuccess/tryFailure) so that the
    // cancellation cause stored in `result` is published by the subsequent
    // terminal-state release write, not after it. This avoids a window where
    // getCause() could observe CANCELLED but still see a null result.
    if (!(state == NEW && STATE.compareAndSet(this, NEW, COMPLETING))) {
      return false;
    }
    // Independent cancellations get distinct exceptions. A propagated
    // cancellation retains the original exception, including any custom fields.
    result = asCancellation(cause);
    if (mayInterruptIfRunning) {
      STATE.setRelease(this, INTERRUPTING);
      try {
        // in case call to interrupt throws exception
        interruptTask(); // ends with STATE.setRelease(INTERRUPTED), publishing result
      }
      finally {
        finishCompletion();
      }
    }
    else {
      STATE.setRelease(this, CANCELLED); // terminal state publishes result
      finishCompletion();
    }
    return true;
  }

  /**
   * Normalize a cancellation cause to a {@link CancellationException}.
   * <p>A {@link CancellationException} (or subclass) is returned as-is so
   * caller-supplied structured cancellation causes keep their type and fields.
   * Any other {@link Throwable} is wrapped into a lightweight
   * {@link LeanCancellationException}, retaining the original as its cause.
   */
  private static CancellationException asCancellation(@Nullable Throwable cause) {
    if (cause instanceof CancellationException ce) {
      return ce;
    }
    return new LeanCancellationException(null, cause);
  }

  @Override
  protected CancellationException createCancellation(String reason) {
    return new LeanCancellationException(reason, null);
  }

  /**
   * Subclasses can override this method to implement interruption of the future's
   * computation. The method is invoked automatically by a successful call to
   * {@link #cancel(boolean) cancel(true)}.
   * <p>The default implementation is empty.
   */
  protected void interruptTask() {
    STATE.setRelease(this, INTERRUPTED);
  }

  @Override
  public @Nullable Throwable getCause() {
    int s = state;
    if (s == EXCEPTIONAL || s >= CANCELLED) {
      return (Throwable) result;
    }
    return null;
  }

  @Override
  @SuppressWarnings("unchecked")
  public @Nullable V getNow() {
    return state == NORMAL ? (V) result : null;
  }

  /**
   * {@inheritDoc}
   *
   * @throws CancellationException {@inheritDoc}
   */
  @Override
  public V get() throws InterruptedException, ExecutionException {
    int s = state;
    if (s <= COMPLETING)
      s = awaitDone(false, 0L);
    return report(s);
  }

  /**
   * {@inheritDoc}
   *
   * @throws CancellationException {@inheritDoc}
   */
  @Override
  public V get(long timeout, TimeUnit unit) throws InterruptedException, ExecutionException, TimeoutException {
    int s = state;
    if (s <= COMPLETING && (s = awaitDone(true, unit.toNanos(timeout))) <= COMPLETING) {
      throw new TimeoutException("Timeout, after %s seconds".formatted(unit.toSeconds(timeout)));
    }
    return report(s);
  }

  @Override
  public AbstractFuture<V> await() throws InterruptedException {
    if (state <= COMPLETING) {
      awaitDone(false, 0L);
    }
    return this;
  }

  @Override
  public AbstractFuture<V> awaitUninterruptibly() {
    boolean interrupted = false;
    try {
      while (state <= COMPLETING) {
        try {
          awaitDone(false, 0L);
        }
        catch (InterruptedException e) {
          // Ignore and keep waiting until this future completes;
          // the interrupt status is restored in the finally block
          interrupted = true;
        }
      }
    }
    finally {
      if (interrupted) {
        Thread.currentThread().interrupt();
      }
    }
    return this;
  }

  @Override
  public boolean await(long timeout, TimeUnit unit) throws InterruptedException {
    return state > COMPLETING || awaitDone(true, unit.toNanos(timeout)) > COMPLETING;
  }

  @Override
  public boolean await(long timeoutMillis) throws InterruptedException {
    return state > COMPLETING || awaitDone(true, TimeUnit.MILLISECONDS.toNanos(timeoutMillis)) > COMPLETING;
  }

  /**
   * Notify listeners after completion. Overrides should call {@code super.done()}
   * to preserve listener notification.
   */
  protected void done() {
    notifyListeners();
  }

  protected final void notifyListeners() {
    NotifyTask task;
    synchronized(this) {
      if (listeners == null || submitting != null) {
        return;
      }
      submitting = task = new NotifyTask();
    }
    RejectedExecutionException rejection;
    try {
      rejection = safeExecute(executor, task);
    }
    finally {
      task.detach();
    }
    if (rejection != null) {
      notifyListenersNow(task.batch, rejection);
    }
  }

  private void notifyListenersNow(@Nullable Object batch, @Nullable RejectedExecutionException rejection) {
    if (batch instanceof FutureListener<?> fl) {
      notifyListener(this, fl, rejection);
    }
    else if (batch instanceof FutureListeners holder) {
      for (FutureListener<?> listener : holder.listeners) {
        notifyListener(this, listener, rejection);
      }
    }
  }

  /**
   * Sets the result of this future to the given value unless
   * this future has already been set or has been cancelled.
   * <p>
   * Marks this future as a success and notifies all listeners.
   *
   * @param v the value
   * @return {@code true} if and only if successfully marked this future as
   * a success. Otherwise {@code false} because this future is
   * already marked as either a success or a failure.
   */
  public boolean trySuccess(@Nullable V v) {
    if (STATE.compareAndSet(this, NEW, COMPLETING)) {
      result = v;
      STATE.setRelease(this, NORMAL); // final state
      finishCompletion();
      return true;
    }
    return false;
  }

  /**
   * Complete this future with the given failure unless already completed.
   * A {@link CancellationException} cancels the future without interrupting
   * the running task. Other exceptions complete it with an error.
   *
   * @param t the cause of failure
   * @return {@code true} if and only if successfully marked this future as
   * a failure. Otherwise {@code false} because this future is
   * already marked as either a success or a failure.
   */
  public boolean tryFailure(Throwable t) {
    Assert.notNull(t, "Throwable cause is required");
    if (t instanceof CancellationException) {
      return cancel(t, false);
    }
    if (STATE.compareAndSet(this, NEW, COMPLETING)) {
      result = t;
      STATE.setRelease(this, EXCEPTIONAL); // final state
      finishCompletion();
      return true;
    }
    return false;
  }

  /**
   * Returns result or throws exception for completed task.
   *
   * @param s completed state value
   */
  @SuppressWarnings("unchecked")
  private @Nullable V report(int s) throws ExecutionException {
    if (s == NORMAL) {
      return (V) result;
    }
    if (s >= CANCELLED) {
      throw (CancellationException) result;
    }
    throw new ExecutionException((Throwable) result);
  }

  /**
   * Removes and signals all waiting threads, invokes done(), and
   * nulls out callable.
   */
  private void finishCompletion() {
    // assert state > COMPLETING;
    for (Waiter q; (q = waiters) != null; ) {
      if (WAITERS.weakCompareAndSet(this, q, null)) {
        for (; ; ) {
          Thread t = q.thread;
          if (t != null) {
            q.thread = null;
            LockSupport.unpark(t);
          }
          Waiter next = q.next;
          if (next == null)
            break;
          q.next = null; // unlink to help gc
          q = next;
        }
        break;
      }
    }
    done();
  }

  /**
   * Awaits completion or aborts on interrupt or timeout.
   *
   * @param timed true if use timed waits
   * @param nanos time to wait, if timed
   * @return state upon completion or at timeout
   */
  private int awaitDone(boolean timed, long nanos) throws InterruptedException {
    // The code below is very delicate, to achieve these goals:
    // - call nanoTime exactly once for each call to park
    // - if nanos <= 0L, return promptly without allocation or nanoTime
    // - if nanos == Long.MIN_VALUE, don't underflow
    // - if nanos == Long.MAX_VALUE, and nanoTime is non-monotonic
    //   and we suffer a spurious wakeup, we will do no worse than
    //   to park-spin for a while
    long startTime = 0L;    // Special value 0L means not yet parked
    Waiter q = null;
    boolean queued = false;
    for (; ; ) {
      int s = state;
      if (s > COMPLETING) {
        if (q != null) {
          q.thread = null;
        }
        return s;
      }
      else if (s == COMPLETING) {
        // Completion won the race. Wait for the outcome to be published.
        Thread.yield();
      }
      else if (Thread.interrupted()) {
        removeWaiter(q);
        throw new InterruptedException();
      }
      else if (q == null) {
        if (timed && nanos <= 0L) {
          return s;
        }
        q = new Waiter();
      }
      else if (!queued) {
        queued = WAITERS.weakCompareAndSet(this, q.next = waiters, q);
      }
      else if (timed) {
        final long parkNanos;
        if (startTime == 0L) { // first time
          startTime = System.nanoTime();
          if (startTime == 0L) {
            startTime = 1L;
          }
          parkNanos = nanos;
        }
        else {
          long elapsed = System.nanoTime() - startTime;
          if (elapsed >= nanos) {
            removeWaiter(q);
            return state;
          }
          parkNanos = nanos - elapsed;
        }
        // nanoTime may be slow; recheck before parking
        if (state < COMPLETING) {
          LockSupport.parkNanos(this, parkNanos);
        }
      }
      else {
        LockSupport.park(this);
      }
    }
  }

  /**
   * Tries to unlink a timed-out or interrupted wait node to avoid
   * accumulating garbage.  Internal nodes are simply unspliced
   * without CAS since it is harmless if they are traversed anyway
   * by releasers.  To avoid effects of unsplicing from already
   * removed nodes, the list is retraversed in case of an apparent
   * race.  This is slow when there are a lot of nodes, but we don't
   * expect lists to be long enough to outweigh higher-overhead
   * schemes.
   */
  private void removeWaiter(@Nullable Waiter node) {
    if (node != null) {
      node.thread = null;
      retry:
      while (true) {        // restart on removeWaiter race
        for (Waiter pred = null, q = waiters, s; q != null; q = s) {
          s = q.next;
          if (q.thread != null) {
            pred = q;
          }
          else if (pred != null) {
            pred.next = s;
            if (pred.thread == null) { // check for race
              continue retry;
            }
          }
          else if (!WAITERS.compareAndSet(this, q, s)) {
            continue retry;
          }
        }
        break;
      }
    }
  }

  /**
   * Returns a string representation of this FutureTask.
   * <p>
   * The default implementation returns a string identifying this
   * FutureTask, as well as its completion state.  The state, in
   * brackets, contains one of the strings {@code "Completed Normally"},
   * {@code "Completed Exceptionally"}, {@code "Cancelled"}, or {@code
   * "Not completed"}.
   *
   * @return a string representation of this FutureTask
   */
  @Override
  public String toString() {
    final String status = switch (state) {
      case NORMAL -> "[Completed normally]";
      case EXCEPTIONAL -> "[Completed exceptionally: %s]".formatted(result);
      case CANCELLED, INTERRUPTING, INTERRUPTED -> "[Cancelled]";
      default -> notCompletedString();
    };
    return super.toString() + status;
  }

  protected String notCompletedString() {
    return "[Not completed]";
  }

  // VarHandle mechanics
  private static final VarHandle STATE;
  private static final VarHandle WAITERS;

  static {
    try {
      var l = MethodHandles.lookup();
      STATE = l.findVarHandle(AbstractFuture.class, "state", int.class);
      WAITERS = l.findVarHandle(AbstractFuture.class, "waiters", Waiter.class);
    }
    catch (ReflectiveOperationException e) {
      throw new ExceptionInInitializerError(e);
    }
  }

  private static final class LeanCancellationException extends CancellationException {

    @Serial
    private static final long serialVersionUID = 1L;

    private static final StackTraceElement[] CANCELLATION_STACK = {
            new StackTraceElement(AbstractFuture.class.getName(), "cancel(...)", null, -1)
    };

    LeanCancellationException(@Nullable String reason, @Nullable Throwable cause) {
      super(reason);
      if (cause != null) {
        initCause(cause);
      }
    }

    // Suppress a warning since the method doesn't need synchronization
    @Override
    public Throwable fillInStackTrace() {
      setStackTrace(CANCELLATION_STACK);
      return this;
    }

  }

  private final class NotifyTask implements Runnable {

    private @Nullable Object batch;

    // Claim this batch at the start of execution or when submission returns,
    // whichever comes first. Inline callbacks can then register new listeners,
    // and rejection of a later task cannot discard an already accepted batch.
    void detach() {
      synchronized(AbstractFuture.this) {
        if (submitting == this) {
          batch = listeners;
          listeners = null;
          submitting = null;
        }
      }
    }

    @Override
    public void run() {
      detach();
      notifyListenersNow(batch, null);
    }
  }

  /**
   * Simple linked list nodes to record waiting threads in a Treiber
   * stack.  See other classes such as Phaser and SynchronousQueue
   * for more detailed explanation.
   */
  static final class Waiter {

    public volatile @Nullable Thread thread = Thread.currentThread();

    public volatile @Nullable Waiter next;
  }

}
