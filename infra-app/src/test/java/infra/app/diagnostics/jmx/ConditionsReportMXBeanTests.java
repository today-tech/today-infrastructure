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

import org.junit.jupiter.api.Test;

import java.util.List;

import infra.app.diagnostics.jmx.ConditionsReportMXBean.MessageAndConditionDescriptor;
import infra.context.annotation.Condition;
import infra.context.condition.ConditionEvaluationReport;
import infra.context.condition.ConditionMessage;
import infra.context.condition.ConditionOutcome;
import infra.context.support.GenericApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;

class ConditionsReportMXBeanTests {

  @Test
  void capturesIndependentContextReportsAndKeepsBothOutcomesOfPartialMatches() {
    try (var parent = new GenericApplicationContext(); var child = new GenericApplicationContext(parent)) {
      parent.setId("parent");
      child.setId("child");
      Condition condition = (context, metadata) -> true;
      var parentReport = ConditionEvaluationReport.get(parent.getBeanFactory());
      parentReport.recordConditionEvaluation("example.OnlyParent", condition, ConditionOutcome.match());
      var childReport = ConditionEvaluationReport.get(child.getBeanFactory());
      childReport.recordConditionEvaluation("example.Mixed", condition, ConditionOutcome.match("class present"));
      childReport.recordConditionEvaluation("example.Mixed", condition, ConditionOutcome.noMatch(ConditionMessage.empty()));
      childReport.recordExclusions(List.of("example.Excluded"));
      childReport.recordEvaluationCandidates(List.of("example.Unconditional"));

      var diagnostic = new ConditionsReportMXBeanImpl();
      diagnostic.capture(child);
      childReport.recordExclusions(List.of("example.Later"));
      var contexts = diagnostic.getConditionsReportData().contexts();
      assertThat(contexts).containsOnlyKeys("parent", "child");
      assertThat(contexts.get("parent").parentId()).isNull();
      assertThat(contexts.get("parent").positiveMatches().get("example.OnlyParent"))
              .extracting(MessageAndConditionDescriptor::message).containsExactly("matched");

      var childSnapshot = contexts.get("child");
      assertThat(childSnapshot.parentId()).isEqualTo("parent");
      assertThat(childSnapshot.positiveMatches()).isEmpty();
      var mixed = childSnapshot.negativeMatches().get("example.Mixed");
      assertThat(mixed.matched()).extracting(MessageAndConditionDescriptor::message).containsExactly("class present");
      assertThat(mixed.notMatched()).extracting(MessageAndConditionDescriptor::message).containsExactly("did not match");
      assertThat(childSnapshot.exclusions()).containsExactly("example.Excluded");
      assertThat(childSnapshot.unconditionalClasses()).containsExactly("example.Unconditional");
    }
  }
}
