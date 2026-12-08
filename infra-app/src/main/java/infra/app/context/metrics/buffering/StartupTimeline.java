/*
 * Copyright 2012-present the original author or authors.
 */

// Modifications Copyright 2017 - 2026 the TODAY authors.

package infra.app.context.metrics.buffering;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import infra.core.metrics.StartupStep;

/**
 * A snapshot of completed steps recorded by {@link BufferingApplicationStartup}.
 *
 * @author Brian Clozel
 * @since 1.0
 */
public class StartupTimeline {

  private final Instant startTime;

  private final List<TimelineEvent> events;

  StartupTimeline(Instant startTime, List<TimelineEvent> events) {
    this.startTime = startTime;
    this.events = List.copyOf(events);
  }

  /**
   * @return the start time of the recording
   */
  public Instant getStartTime() {
    return this.startTime;
  }

  /**
   * @return the events captured in this snapshot
   */
  public List<TimelineEvent> getEvents() {
    return this.events;
  }

  /**
   * A completed startup step and its timing.
   */
  public static class TimelineEvent {

    private final BufferedStartupStep step;

    private final Instant endTime;

    private final Duration duration;

    TimelineEvent(BufferedStartupStep step, Instant endTime) {
      this.step = step;
      this.endTime = endTime;
      this.duration = Duration.between(step.getStartTime(), endTime);
    }

    /**
     * @return the start time of this step
     */
    public Instant getStartTime() {
      return this.step.getStartTime();
    }

    /**
     * @return the end time of this step
     */
    public Instant getEndTime() {
      return this.endTime;
    }

    /**
     * @return the elapsed duration of this step
     */
    public Duration getDuration() {
      return this.duration;
    }

    /**
     * @return the completed startup step
     */
    public StartupStep getStartupStep() {
      return this.step;
    }
  }
}
