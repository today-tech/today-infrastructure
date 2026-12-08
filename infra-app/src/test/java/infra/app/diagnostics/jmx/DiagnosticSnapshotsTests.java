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

import java.time.Duration;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import infra.app.context.metrics.buffering.BufferingApplicationStartup;
import infra.app.diagnostics.jmx.ScheduledTasksMXBean.TaskDescriptor;
import infra.app.diagnostics.jmx.StartupMXBean.TagDescriptor;
import infra.beans.factory.config.BeanDefinition;
import infra.beans.factory.support.RootBeanDefinition;
import infra.context.support.GenericApplicationContext;
import infra.scheduling.config.CronTask;
import infra.scheduling.config.FixedRateTask;
import infra.scheduling.config.OneTimeTask;
import infra.scheduling.config.ScheduledTaskHolder;
import infra.scheduling.config.ScheduledTaskRegistrar;
import infra.scheduling.config.TriggerTask;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

class DiagnosticSnapshotsTests {

  @Test
  void keepsLocalBeansSeparateAcrossContextsWithoutInstantiatingExcludedDefinitions() {
    var created = new AtomicInteger();
    try (var parent = new GenericApplicationContext(); var child = new GenericApplicationContext(parent)) {
      parent.setId("parent");
      child.setId("child");
      parent.registerBeanDefinition("shared", new RootBeanDefinition(StringBuilder.class));
      child.registerBeanDefinition("shared", new RootBeanDefinition(StringBuffer.class));

      var prototype = new RootBeanDefinition(StringBuilder.class);
      prototype.setScope(BeanDefinition.SCOPE_PROTOTYPE);
      child.registerBeanDefinition("prototype", prototype);
      var template = new RootBeanDefinition(StringBuilder.class);
      template.setAbstract(true);
      child.registerBeanDefinition("template", template);
      var infrastructure = new RootBeanDefinition(StringBuilder.class);
      infrastructure.setRole(BeanDefinition.ROLE_INFRASTRUCTURE);
      child.registerBeanDefinition("infrastructure", infrastructure);
      child.registerBean("lazy", StringBuilder.class, () -> {
        created.incrementAndGet();
        return new StringBuilder();
      }, definition -> definition.setLazyInit(true));
      parent.refresh();
      child.refresh();

      var data = new BeansMXBeanImpl(child, () -> true).getBeansSnapshotData();
      assertThat(data.contexts()).containsOnlyKeys("child", "parent");
      var childBeans = data.contexts().get("child");
      assertThat(childBeans.parentId()).isEqualTo("parent");
      assertThat(childBeans.beans()).doesNotContainKeys("template", "infrastructure", "lazy");
      assertThat(childBeans.beans().get("prototype").scope()).isEqualTo("prototype");
      assertThat(childBeans.beans().get("shared").type()).isEqualTo(StringBuffer.class.getName());
      assertThat(data.contexts().get("parent").beans().get("shared").type()).isEqualTo(StringBuilder.class.getName());
      assertThat(created.get()).isZero();
    }
  }

  @Test
  void describesSchedulesOnceAndReportsFailureByType() {
    var registrar = new ScheduledTaskRegistrar();
    Runnable success = () -> {
    };
    var rate = new FixedRateTask(success, Duration.ofSeconds(10), Duration.ofSeconds(2));
    var failing = new OneTimeTask(() -> {
      throw new IllegalStateException("fixture-private-detail");
    }, Duration.ofSeconds(3));
    var rateHandle = registrar.scheduleFixedRateTask(rate);
    var failureHandle = registrar.scheduleOneTimeTask(failing);
    var cronHandle = registrar.scheduleCronTask(new CronTask(success, "0 0 0 * * *"));
    var triggerHandle = registrar.scheduleTriggerTask(new TriggerTask(success, context -> null));
    rate.getRunnable().run();
    assertThatIllegalStateException().isThrownBy(failing.getRunnable()::run);

    try (var parent = new GenericApplicationContext(); var child = new GenericApplicationContext(parent)) {
      parent.setId("parent");
      child.setId("child");
      parent.getBeanFactory().registerSingleton("parentTasks", (ScheduledTaskHolder) () -> Set.of(rateHandle, cronHandle));
      child.getBeanFactory().registerSingleton("childTasks", (ScheduledTaskHolder) () -> Set.of(rateHandle, failureHandle, triggerHandle));
      parent.refresh();
      child.refresh();
      var data = new ScheduledTasksMXBeanImpl(child, () -> true).getScheduledTasksData();
      assertThat(data.tasks()).extracting(TaskDescriptor::type).containsExactlyInAnyOrder("fixed-rate", "one-time", "cron", "custom");
      assertThat(data.tasks()).filteredOn(task -> task.type().equals("fixed-rate")).singleElement().satisfies(task -> {
        assertThat(task.contextId()).isEqualTo("child");
        assertThat(task.intervalMillis()).isEqualTo(10_000L);
        assertThat(task.initialDelayMillis()).isEqualTo(2_000L);
        assertThat(task.lastStatus()).isEqualTo("SUCCESS");
        assertThat(task.lastExecution()).isNotNull();
      });
      assertThat(data.tasks()).filteredOn(task -> task.type().equals("one-time")).singleElement().satisfies(task -> {
        assertThat(task.lastStatus()).isEqualTo("ERROR");
        assertThat(task.errorType()).isEqualTo(IllegalStateException.class.getName());
        assertThat(task.nextExecution()).isNull();
      });
      assertThat(data.tasks()).filteredOn(task -> task.type().equals("cron")).singleElement().satisfies(task -> {
        assertThat(task.contextId()).isEqualTo("parent");
        assertThat(task.expression()).isEqualTo("0 0 0 * * *");
        assertThat(task.lastStatus()).isEqualTo("NONE");
      });
      assertThat(data.toString()).doesNotContain("fixture-private-detail");
    }
  }

  @Test
  void startupSnapshotKeepsStepRelationshipsAndOmitsUnlistedTags() {
    var recorder = new BufferingApplicationStartup(10);
    try (var root = recorder.start("infra.root")) {
      recorder.start("infra.child").tag("beanName", "exampleBean").tag("custom", "fixture-private-detail").end();
    }
    var diagnostic = new StartupMXBeanImpl();
    diagnostic.started(Duration.ofMillis(40));
    diagnostic.capture(Duration.ofMillis(35), recorder);
    recorder.start("infra.after-ready").end();

    assertThat(diagnostic.getStartupData().afterRefreshMillis()).isNull();
    var events = diagnostic.getStartupTimelineData().events();
    assertThat(events).hasSize(2);
    var child = events.get(0);
    var root = events.get(1);
    assertThat(root.name()).isEqualTo("infra.root");
    assertThat(root.parentId()).isNull();
    assertThat(child.parentId()).isEqualTo(root.id());
    assertThat(child.tags()).containsExactly(new TagDescriptor("beanName", "exampleBean"));
    assertThat(diagnostic.getStartupTimelineData().events()).isEqualTo(events);
    diagnostic.clear();
    assertThat(diagnostic.getStartupTimelineData()).isNull();
    assertThat(diagnostic.getStartupData()).isNull();
  }
}
