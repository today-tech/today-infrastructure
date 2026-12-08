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
import java.util.Map;
import java.util.Set;

import javax.management.MXBean;

/**
 * Read-only diagnostics for application startup conditions.
 *
 * @author <a href="https://github.com/TAKETODAY">海子 Yang</a>
 * @since 1.0
 */
@MXBean
public interface ConditionsReportMXBean {

  /**
   * Return the recorded startup condition outcomes.
   *
   * @return the report, or {@code null} before the application is ready
   */
  @Nullable ConditionsDescriptor getConditionsReportData();

  /**
   * @param contexts the condition reports keyed by application context ID
   */
  record ConditionsDescriptor(Map<String, ContextConditionsDescriptor> contexts) {
  }

  /**
   * @param positiveMatches the sources for which all conditions matched
   * @param negativeMatches the sources with at least one non-matching condition
   * @param exclusions the excluded configuration classes
   * @param unconditionalClasses the configuration classes without conditions
   * @param parentId the parent context ID, or {@code null} if absent
   */
  record ContextConditionsDescriptor(Map<String, List<MessageAndConditionDescriptor>> positiveMatches,
          Map<String, MessageAndConditionsDescriptor> negativeMatches, List<String> exclusions,
          Set<String> unconditionalClasses, @Nullable String parentId) {
  }

  /**
   * @param notMatched the conditions that did not match
   * @param matched the conditions that matched on the same source
   */
  record MessageAndConditionsDescriptor(List<MessageAndConditionDescriptor> notMatched,
          List<MessageAndConditionDescriptor> matched) {
  }

  /**
   * @param condition the condition class name
   * @param message the recorded outcome message
   */
  record MessageAndConditionDescriptor(String condition, String message) {
  }
}
