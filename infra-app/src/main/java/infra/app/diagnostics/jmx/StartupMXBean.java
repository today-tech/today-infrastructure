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
 * Read-only application startup timings.
 *
 * @author <a href="https://github.com/TAKETODAY">海子 Yang</a>
 * @since 1.0
 */
@MXBean
public interface StartupMXBean {

  /**
   * Return startup timings when the application is ready and the diagnostic is enabled.
   *
   * @return the startup timings, or {@code null} if unavailable
   */
  @Nullable StartupDescriptor getStartupData();

  /**
   * Return the completed startup steps captured when the application became ready.
   *
   * @return the startup timeline, or {@code null} if no buffering recorder was installed
   */
  @Nullable TimelineDescriptor getStartupTimelineData();

  /**
   * @param startedMillis elapsed milliseconds at the started event, if known
   * @param readyMillis elapsed milliseconds at the ready event, if known
   * @param afterRefreshMillis elapsed milliseconds between the two events, if known
   */
  record StartupDescriptor(@Nullable Long startedMillis, @Nullable Long readyMillis, @Nullable Long afterRefreshMillis) {
  }

  /**
   * @param startTime the recording start time in ISO-8601 format
   * @param events the completed startup steps
   */
  record TimelineDescriptor(String startTime, List<StepDescriptor> events) {
  }

  /**
   * @param id the unique step ID
   * @param parentId the enclosing step ID, if known
   * @param name the step name
   * @param startTime the step start time in ISO-8601 format
   * @param endTime the step end time in ISO-8601 format
   * @param durationNanos the elapsed duration in nanoseconds
   * @param tags selected framework tags
   */
  record StepDescriptor(long id, @Nullable Long parentId, String name, String startTime, String endTime,
          long durationNanos, List<TagDescriptor> tags) {
  }

  /**
   * @param key the tag key
   * @param value the tag value
   */
  record TagDescriptor(String key, String value) {
  }
}
