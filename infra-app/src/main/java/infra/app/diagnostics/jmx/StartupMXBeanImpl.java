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

package infra.app.diagnostics.jmx;

import org.jspecify.annotations.Nullable;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import infra.app.context.metrics.buffering.BufferingApplicationStartup;
import infra.app.context.metrics.buffering.StartupTimeline;
import infra.core.metrics.ApplicationStartup;

final class StartupMXBeanImpl implements StartupMXBean {

  private static final Set<String> TAG_KEYS = Set.of("beanName", "beanType", "classCount");

  private @Nullable Long startedMillis;

  private volatile @Nullable Snapshot snapshot;

  @Override
  public @Nullable StartupDescriptor getStartupData() {
    var current = this.snapshot;
    return current == null ? null : current.timings();
  }

  @Override
  public @Nullable TimelineDescriptor getStartupTimelineData() {
    var current = this.snapshot;
    return current == null ? null : current.timeline();
  }

  void started(@Nullable Duration duration) {
    this.startedMillis = duration == null ? null : duration.toMillis();
  }

  void capture(@Nullable Duration readyDuration, ApplicationStartup recorder) {
    Long ready = readyDuration == null ? null : readyDuration.toMillis();
    Long started = this.startedMillis;
    Long afterRefresh = ready != null && started != null && ready >= started ? ready - started : null;
    var timings = new StartupDescriptor(started, ready, afterRefresh);
    var timeline = recorder instanceof BufferingApplicationStartup buffering ? describe(buffering.getBufferedTimeline()) : null;
    this.snapshot = new Snapshot(timings, timeline);
  }

  void clear() {
    this.snapshot = null;
    this.startedMillis = null;
  }

  private static TimelineDescriptor describe(StartupTimeline timeline) {
    var steps = new ArrayList<StepDescriptor>(timeline.getEvents().size());
    for (var event : timeline.getEvents()) {
      var step = event.getStartupStep();
      var tags = new ArrayList<TagDescriptor>();
      for (var tag : step.getTags()) {
        if (TAG_KEYS.contains(tag.getKey())) {
          tags.add(new TagDescriptor(tag.getKey(), tag.getValue()));
        }
      }
      steps.add(new StepDescriptor(step.getId(), step.getParentId(), step.getName(), event.getStartTime().toString(),
              event.getEndTime().toString(), event.getDuration().toNanos(), List.copyOf(tags)));
    }
    return new TimelineDescriptor(timeline.getStartTime().toString(), List.copyOf(steps));
  }

  private record Snapshot(StartupDescriptor timings, @Nullable TimelineDescriptor timeline) {
  }
}
