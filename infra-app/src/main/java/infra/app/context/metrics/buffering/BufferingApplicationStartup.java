/*
 * Copyright 2012-present the original author or authors.
 */

// Modifications Copyright 2017 - 2026 the TODAY authors.

package infra.app.context.metrics.buffering;

import org.jspecify.annotations.Nullable;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import infra.app.context.metrics.buffering.StartupTimeline.TimelineEvent;
import infra.core.metrics.ApplicationStartup;
import infra.core.metrics.StartupStep;
import infra.util.Assert;

/**
 * An {@link ApplicationStartup} that records the timing of completed steps in a bounded
 * buffer. Once full, the buffer skips new events until it is drained.
 *
 * @author Brian Clozel
 * @author Phillip Webb
 * @since 1.0
 */
public class BufferingApplicationStartup implements ApplicationStartup {

  private final int capacity;

  private final Clock clock;

  private final List<TimelineEvent> events = new ArrayList<>();

  private Instant startTime;

  private long nextId;

  private @Nullable BufferedStartupStep current;

  private volatile Predicate<StartupStep> filter = step -> true;

  /**
   * Create a recorder with a bounded buffer and start recording.
   *
   * @param capacity maximum number of buffered events
   */
  public BufferingApplicationStartup(int capacity) {
    this(capacity, Clock.systemDefaultZone());
  }

  BufferingApplicationStartup(int capacity, Clock clock) {
    Assert.isTrue(capacity >= 0, "Capacity must not be negative");
    this.capacity = capacity;
    this.clock = clock;
    this.startTime = clock.instant();
  }

  /**
   * Reset the start time when no events are currently buffered.
   */
  public synchronized void startRecording() {
    Assert.state(this.events.isEmpty(), "Cannot restart recording once steps have been buffered");
    this.startTime = this.clock.instant();
  }

  /**
   * Add a filter. A step must match all filters to be recorded.
   *
   * @param filter the filter to add
   */
  public synchronized void addFilter(Predicate<StartupStep> filter) {
    this.filter = this.filter.and(filter);
  }

  @Override
  public synchronized StartupStep start(String name) {
    var step = new BufferedStartupStep(latestActive(), name, this.nextId++, this.clock.instant(), this::record);
    this.current = step;
    return step;
  }

  private void record(BufferedStartupStep step) {
    Instant endTime = this.clock.instant();
    boolean accepted = false;
    try {
      accepted = this.filter.test(step);
    }
    finally {
      synchronized(this) {
        this.current = latestActive();
        if (accepted && this.events.size() < this.capacity) {
          this.events.add(new TimelineEvent(step, endTime));
        }
      }
    }
  }

  private @Nullable BufferedStartupStep latestActive() {
    var step = this.current;
    while (step != null && step.isEnded()) {
      step = step.getParent();
    }
    return step;
  }

  /**
   * Return a snapshot without removing any events from the buffer.
   *
   * @return the currently buffered timeline
   */
  public synchronized StartupTimeline getBufferedTimeline() {
    return new StartupTimeline(this.startTime, this.events);
  }

  /**
   * Return a snapshot and clear the buffer so that new steps can be recorded.
   *
   * @return the drained timeline
   */
  public synchronized StartupTimeline drainBufferedTimeline() {
    var timeline = getBufferedTimeline();
    this.events.clear();
    return timeline;
  }
}
