/*
 * Copyright 2012-present the original author or authors.
 */

// Modifications Copyright 2017 - 2026 the TODAY authors.

package infra.app.context.metrics.buffering;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import infra.app.context.metrics.buffering.StartupTimeline.TimelineEvent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

class BufferingApplicationStartupTests {

  @Test
  void snapshotsDoNotConsumeEventsAndDrainingFreesCapacity() {
    var startup = new BufferingApplicationStartup(2);
    startup.start("first").end();
    startup.start("second").end();
    startup.start("third").end();

    var snapshot = startup.getBufferedTimeline();
    assertThat(snapshot.getEvents()).hasSize(2);
    assertThat(startup.drainBufferedTimeline().getEvents()).isEqualTo(snapshot.getEvents());
    assertThat(startup.getBufferedTimeline().getEvents()).isEmpty();
    startup.start("fourth").end();
    assertThat(startup.getBufferedTimeline().getEvents()).hasSize(1);
    assertThat(snapshot.getEvents()).hasSize(2);
  }

  @Test
  void combinesFiltersWithoutChangingParentIds() {
    var startup = new BufferingApplicationStartup(5);
    startup.addFilter(step -> step.getName().startsWith("infra."));
    startup.addFilter(step -> !step.getName().endsWith(".skip"));
    try (var parent = startup.start("filtered")) {
      startup.start("infra.child").end();
      startup.start("infra.skip").end();
    }

    assertThat(startup.getBufferedTimeline().getEvents()).singleElement()
            .extracting(TimelineEvent::getStartupStep).satisfies(step -> {
              assertThat(step.getName()).isEqualTo("infra.child");
              assertThat(step.getParentId()).isZero();
            });
  }

  @Test
  void recordsTimesAndTagsAndDoesNotRecordAnEndedStepTwice() {
    Instant time = Instant.parse("2026-01-01T00:00:00Z");
    var startup = new BufferingApplicationStartup(5, Clock.fixed(time, ZoneOffset.UTC));
    var root = startup.start("root");
    var child = startup.start("child").tag("beanName", () -> "sampleBean");
    root.end();
    child.end();
    child.end();

    var timeline = startup.getBufferedTimeline();
    assertThat(timeline.getStartTime()).isEqualTo(time);
    assertThat(timeline.getEvents()).hasSize(2);
    var childEvent = timeline.getEvents().get(1);
    assertThat(childEvent.getStartTime()).isEqualTo(time);
    assertThat(childEvent.getEndTime()).isEqualTo(time);
    assertThat(childEvent.getDuration()).isEqualTo(Duration.ZERO);
    assertThat(child.getTags()).singleElement().satisfies(tag -> {
      assertThat(tag.getKey()).isEqualTo("beanName");
      assertThat(tag.getValue()).isEqualTo("sampleBean");
    });
    assertThatIllegalStateException().isThrownBy(() -> child.tag("other", "value"));
    assertThatIllegalStateException().isThrownBy(startup::startRecording);
  }

  @Test
  void concurrentCompletionRespectsCapacity() throws Exception {
    var startup = new BufferingApplicationStartup(10);
    var steps = IntStream.range(0, 100).mapToObj(index -> startup.start("step-" + index)).toList();
    var executor = Executors.newFixedThreadPool(8);
    try {
      var completions = steps.stream().map(step -> executor.submit(step::end)).toList();
      for (var completion : completions) {
        completion.get();
      }
      assertThat(startup.getBufferedTimeline().getEvents()).hasSize(10);
    }
    finally {
      executor.shutdownNow();
    }
  }

}
