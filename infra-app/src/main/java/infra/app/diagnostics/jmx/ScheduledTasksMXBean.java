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

import java.util.List;

import javax.management.MXBean;

/**
 * Read-only view of the application's registered schedules.
 *
 * @author <a href="https://github.com/TAKETODAY">海子 Yang</a>
 * @since 1.0
 */
@MXBean
public interface ScheduledTasksMXBean {

  /**
   * Return the registered schedules and their latest execution outcomes.
   *
   * @return the current schedules, or {@code null} if unavailable
   */
  @Nullable ScheduledTasksDescriptor getScheduledTasksData();

  /**
   * @param tasks the registered tasks
   */
  record ScheduledTasksDescriptor(List<TaskDescriptor> tasks) {
  }

  /**
   * @param contextId the application context ID
   * @param target the task description
   * @param type the schedule type
   * @param expression the cron expression, if applicable
   * @param intervalMillis the interval in milliseconds, if applicable
   * @param initialDelayMillis the initial delay in milliseconds, if applicable
   * @param nextExecution the next execution time in ISO-8601 format, if known
   * @param lastExecution the last execution start time in ISO-8601 format, if known
   * @param lastStatus the status of the most recent execution
   * @param errorType the exception class on failure, if known
   */
  record TaskDescriptor(String contextId, String target, String type, @Nullable String expression,
          @Nullable Long intervalMillis, @Nullable Long initialDelayMillis, @Nullable String nextExecution,
          @Nullable String lastExecution, String lastStatus, @Nullable String errorType) {
  }
}
