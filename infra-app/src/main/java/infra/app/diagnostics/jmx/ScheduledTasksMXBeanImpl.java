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

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.function.BooleanSupplier;

import infra.context.ConfigurableApplicationContext;
import infra.scheduling.config.CronTask;
import infra.scheduling.config.DelayedTask;
import infra.scheduling.config.FixedDelayTask;
import infra.scheduling.config.FixedRateTask;
import infra.scheduling.config.IntervalTask;
import infra.scheduling.config.OneTimeTask;
import infra.scheduling.config.ScheduledTask;
import infra.scheduling.config.ScheduledTaskHolder;
import infra.scheduling.config.Task;

final class ScheduledTasksMXBeanImpl implements ScheduledTasksMXBean {

  private final ConfigurableApplicationContext context;

  private final BooleanSupplier available;

  ScheduledTasksMXBeanImpl(ConfigurableApplicationContext context, BooleanSupplier available) {
    this.context = context;
    this.available = available;
  }

  @Override
  public @Nullable ScheduledTasksDescriptor getScheduledTasksData() {
    if (!this.available.getAsBoolean()) {
      return null;
    }
    var tasks = new ArrayList<TaskDescriptor>();
    var seen = Collections.newSetFromMap(new IdentityHashMap<ScheduledTask, Boolean>());
    @Nullable ConfigurableApplicationContext current = this.context;
    while (current != null) {
      var factory = current.getBeanFactory();
      for (String name : factory.getBeanNamesForType(ScheduledTaskHolder.class, false, false)) {
        if (factory.getSingleton(name) instanceof ScheduledTaskHolder holder) {
          for (var scheduled : holder.getScheduledTasks()) {
            if (seen.add(scheduled)) {
              tasks.add(describe(current.getId(), scheduled));
            }
          }
        }
      }
      current = current.getParent() instanceof ConfigurableApplicationContext parent ? parent : null;
    }
    return new ScheduledTasksDescriptor(List.copyOf(tasks));
  }

  private static TaskDescriptor describe(String contextId, ScheduledTask scheduled) {
    var task = scheduled.getTask();
    var next = scheduled.nextExecution();
    var outcome = task.getLastExecutionOutcome();
    var last = outcome.executionTime();
    var error = outcome.throwable();
    return new TaskDescriptor(contextId, task.toString(), scheduleType(task),
            task instanceof CronTask cron ? cron.getExpression() : null,
            task instanceof IntervalTask interval ? interval.getIntervalDuration().toMillis() : null,
            task instanceof DelayedTask delayed ? delayed.getInitialDelayDuration().toMillis() : null,
            next == null ? null : next.toString(), last == null ? null : last.toString(),
            outcome.status().name(), error == null ? null : error.getClass().getName());
  }

  private static String scheduleType(Task task) {
    if (task instanceof CronTask) {
      return "cron";
    }
    if (task instanceof FixedRateTask) {
      return "fixed-rate";
    }
    if (task instanceof FixedDelayTask) {
      return "fixed-delay";
    }
    return task instanceof OneTimeTask ? "one-time" : "custom";
  }
}
