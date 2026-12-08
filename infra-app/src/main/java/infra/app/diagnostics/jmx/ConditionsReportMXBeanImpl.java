/*
 * Copyright 2012-present the original author or authors.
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

package infra.app.diagnostics.jmx;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

import infra.context.ConfigurableApplicationContext;
import infra.context.condition.ConditionEvaluationReport;
import infra.context.condition.ConditionEvaluationReport.ConditionAndOutcome;
import infra.context.condition.ConditionEvaluationReport.ConditionAndOutcomes;

final class ConditionsReportMXBeanImpl implements ConditionsReportMXBean {

  private volatile @Nullable ConditionsDescriptor snapshot;

  @Override
  public @Nullable ConditionsDescriptor getConditionsReportData() {
    return this.snapshot;
  }

  void capture(ConfigurableApplicationContext context) {
    var contexts = new LinkedHashMap<String, ContextConditionsDescriptor>();
    @Nullable ConfigurableApplicationContext current = context;
    while (current != null) {
      var parent = current.getParent();
      contexts.put(current.getId(), describeContext(current, parent == null ? null : parent.getId()));
      current = parent instanceof ConfigurableApplicationContext configurableParent ? configurableParent : null;
    }
    this.snapshot = new ConditionsDescriptor(contexts);
  }

  void clear() {
    this.snapshot = null;
  }

  private static ContextConditionsDescriptor describeContext(ConfigurableApplicationContext context, @Nullable String parentId) {
    var positiveMatches = new LinkedHashMap<String, List<MessageAndConditionDescriptor>>();
    var negativeMatches = new LinkedHashMap<String, MessageAndConditionsDescriptor>();
    if (context.getBeanFactory().getSingleton(ConditionEvaluationReport.BEAN_NAME) instanceof ConditionEvaluationReport report) {
      report.getConditionAndOutcomesBySource().forEach((source, outcomes) -> {
        if (outcomes.isFullMatch()) {
          positiveMatches.put(source, outcomes.stream().map(ConditionsReportMXBeanImpl::describe).toList());
        }
        else {
          negativeMatches.put(source, describePartialMatch(outcomes));
        }
      });
      return new ContextConditionsDescriptor(positiveMatches, negativeMatches, List.copyOf(report.getExclusions()),
              Set.copyOf(report.getUnconditionalClasses()), parentId);
    }
    return new ContextConditionsDescriptor(positiveMatches, negativeMatches, List.of(), Set.of(), parentId);
  }

  private static MessageAndConditionsDescriptor describePartialMatch(ConditionAndOutcomes outcomes) {
    var matched = new ArrayList<MessageAndConditionDescriptor>();
    var notMatched = new ArrayList<MessageAndConditionDescriptor>();
    for (var entry : outcomes) {
      (entry.outcome.isMatch() ? matched : notMatched).add(describe(entry));
    }
    return new MessageAndConditionsDescriptor(List.copyOf(notMatched), List.copyOf(matched));
  }

  private static MessageAndConditionDescriptor describe(ConditionAndOutcome entry) {
    String message = entry.outcome.getMessage();
    return new MessageAndConditionDescriptor(entry.condition.getClass().getName(),
            message != null ? message : entry.outcome.isMatch() ? "matched" : "did not match");
  }
}
