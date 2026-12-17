/*
 * Copyright 2002-present the original author or authors.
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

// Modifications Copyright 2017 - 2026 the TODAY authors.

package infra.scheduling.concurrent;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.RejectedExecutionHandler;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;

import infra.scheduling.support.CronTrigger;

import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static java.util.concurrent.TimeUnit.NANOSECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/**
 * @author Juergen Hoeller
 */
class CronTriggerExecutionTests {

  private static final String EVERY_SECOND = "*/1 * * * * *";

  private final Queue<ScheduledTask> scheduledTasks = new ArrayDeque<>();

  private final ScheduledExecutorService executor = mock(ScheduledExecutorService.class);

  private final ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler() {
    @Override
    protected ScheduledExecutorService createExecutor(int size, ThreadFactory factory, RejectedExecutionHandler handler) {
      return executor;
    }
  };

  private Instant now = Instant.parse("2026-01-01T00:00:00.250Z");

  private int count;

  @BeforeEach
  void initialize() {
    Clock clock = mock(Clock.class);
    given(clock.getZone()).willReturn(ZoneOffset.UTC);
    given(clock.instant()).willAnswer(call -> now);
    given(executor.schedule(any(Runnable.class), anyLong(), eq(NANOSECONDS))).willAnswer(call -> {
      scheduledTasks.add(new ScheduledTask(call.getArgument(0), call.getArgument(1)));
      return mock(ScheduledFuture.class);
    });
    scheduler.setClock(clock);
    scheduler.initialize();
  }

  @AfterEach
  void shutdown() {
    scheduler.shutdown();
  }

  @Test
  void forLenientExecutionQuick() {
    scheduler.schedule(() -> count++, CronTrigger.forLenientExecution(EVERY_SECOND));
    runNextTask(750);
    runNextTask(1000);
    assertThat(count).isEqualTo(2);
  }

  @Test
  void forLenientExecutionSlow() {
    scheduler.schedule(this::runSlowTask, CronTrigger.forLenientExecution(EVERY_SECOND));
    runNextTask(750);
    // The first task finishes at 2.250s, so the trigger skips the 2s firing.
    assertThat(scheduledTasks).singleElement().satisfies(task ->
            assertThat(task.delayNanos()).isEqualTo(MILLISECONDS.toNanos(750)));
    assertThat(count).isEqualTo(1);
  }

  @Test
  void forFixedExecutionQuick() {
    scheduler.schedule(() -> count++, CronTrigger.forFixedExecution(EVERY_SECOND));
    runNextTask(750);
    runNextTask(1000);
    assertThat(count).isEqualTo(2);
  }

  @Test
  void forFixedExecutionSlow() {
    scheduler.schedule(this::runSlowTask, CronTrigger.forFixedExecution(EVERY_SECOND));
    runNextTask(750);
    runNextTask(-250);
    assertThat(count).isEqualTo(2);
  }

  @Test
  void resumeLenientExecution() {
    scheduler.schedule(() -> count++, CronTrigger.resumeLenientExecution(EVERY_SECOND, now.minusSeconds(2)));
    runNextTask(-1250);
    runNextTask(750);
    assertThat(count).isEqualTo(2);
  }

  @Test
  void resumeFixedExecution() {
    scheduler.schedule(() -> count++, CronTrigger.resumeFixedExecution(EVERY_SECOND, now.minusSeconds(2)));
    runNextTask(-1250);
    runNextTask(-250);
    runNextTask(750);
    assertThat(count).isEqualTo(3);
  }

  private void runSlowTask() {
    count++;
    now = now.plusMillis(1250);
  }

  private void runNextTask(long expectedDelayMillis) {
    assertThat(scheduledTasks).hasSize(1);
    ScheduledTask task = scheduledTasks.remove();
    assertThat(task.delayNanos()).isEqualTo(MILLISECONDS.toNanos(expectedDelayMillis));
    // The executor treats overdue tasks as ready to run immediately.
    now = now.plusNanos(Math.max(0, task.delayNanos()));
    task.command().run();
  }

  private record ScheduledTask(Runnable command, long delayNanos) {
  }

}
