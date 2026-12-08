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

import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.Map;

import javax.management.InstanceAlreadyExistsException;
import javax.management.ObjectName;
import javax.management.StandardMBean;
import javax.management.openmbean.CompositeData;

import infra.app.Application;
import infra.app.ApplicationArguments;
import infra.app.context.event.ApplicationReadyEvent;
import infra.app.context.event.ApplicationStartedEvent;
import infra.context.properties.bind.BindException;
import infra.context.support.GenericApplicationContext;
import infra.core.env.MapPropertySource;
import infra.test.context.FilteredClassLoader;
import infra.util.Feature;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class ApplicationDiagnosticsMXBeanRegistrarTests {

  private static final Map<String, String> ATTRIBUTES = Map.of(
          "Beans", "Beans", "Conditions", "ConditionsReport", "Environment", "Environment",
          "Mappings", "Mappings", "ScheduledTasks", "ScheduledTasks", "Startup", "Startup");

  @Test
  void publishesReadOnlyDiagnosticsOnlyAfterTheOwningContextIsReady() throws Exception {
    var server = ManagementFactory.getPlatformMBeanServer();
    var admin = new ObjectName("diagnostics.test:type=Console,name=\"app,one\"");
    var application = new Application();
    var arguments = new ApplicationArguments();
    try (var context = new GenericApplicationContext(); var other = new GenericApplicationContext()) {
      context.setId("app");
      context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test", Map.of(
              "app.console.diagnostics", "beans,conditions,environment,mappings,scheduled-tasks,startup")));
      context.refresh();
      var registrar = new ApplicationDiagnosticsMXBeanRegistrar(admin, context);
      registrar.afterPropertiesSet();
      try {
        registrar.onApplicationEvent(new ApplicationStartedEvent(application, arguments, context, Duration.ofMillis(20)));
        registrar.onApplicationEvent(new ApplicationStartedEvent(application, arguments, other, Duration.ofMillis(99)));
        registrar.onApplicationEvent(new ApplicationReadyEvent(application, arguments, other, Duration.ofMillis(100)));
        for (var entry : ATTRIBUTES.entrySet()) {
          var name = diagnosticName(admin, entry.getKey());
          assertThat(server.getAttribute(name, entry.getValue())).as(entry.getKey()).isNull();
          assertThat(server.getMBeanInfo(name).getAttributes()).allSatisfy(attribute -> assertThat(attribute.isWritable()).isFalse());
        }
        registrar.onApplicationEvent(new ApplicationReadyEvent(application, arguments, context, Duration.ofMillis(35)));
        for (var entry : ATTRIBUTES.entrySet()) {
          var name = diagnosticName(admin, entry.getKey());
          assertThat(server.getAttribute(name, entry.getValue())).as(entry.getKey()).isInstanceOf(CompositeData.class);
        }
        var startup = (CompositeData) server.getAttribute(diagnosticName(admin, "Startup"), "Startup");
        assertThat(startup.get("startedMillis")).isEqualTo(20L);
        assertThat(startup.get("afterRefreshMillis")).isEqualTo(15L);
      }
      finally {
        registrar.destroy();
      }
      for (String diagnostic : ATTRIBUTES.keySet()) {
        assertThat(server.isRegistered(diagnosticName(admin, diagnostic))).isFalse();
      }
    }
  }

  @Test
  void rollsBackItsRegistrationsOnCollisionAndCanRetry() throws Exception {
    var server = ManagementFactory.getPlatformMBeanServer();
    var admin = new ObjectName("diagnostics.test:type=Console,name=collision");
    var collision = diagnosticName(admin, "ScheduledTasks");
    var foreign = server.registerMBean(new StandardMBean(() -> {
    }, Runnable.class), collision);
    try (var context = new GenericApplicationContext()) {
      var registrar = new ApplicationDiagnosticsMXBeanRegistrar(admin, context);
      try {
        assertThatExceptionOfType(InstanceAlreadyExistsException.class).isThrownBy(registrar::afterPropertiesSet);
        for (String diagnostic : ATTRIBUTES.keySet()) {
          if (!"ScheduledTasks".equals(diagnostic)) {
            assertThat(server.isRegistered(diagnosticName(admin, diagnostic))).isFalse();
          }
        }
        assertThat(server.getObjectInstance(collision)).isEqualTo(foreign);
        server.unregisterMBean(collision);
        registrar.afterPropertiesSet();
        assertThat(server.isRegistered(collision)).isTrue();
      }
      finally {
        registrar.destroy();
      }
    }
    finally {
      if (server.isRegistered(collision)) {
        server.unregisterMBean(collision);
      }
    }
  }

  @Test
  void registersOtherDiagnosticsWithoutMvcOnTheClasspath() throws Exception {
    var server = ManagementFactory.getPlatformMBeanServer();
    var admin = new ObjectName("diagnostics.test:type=Console,name=noMvc");
    try (var context = new GenericApplicationContext();
            var loader = new FilteredClassLoader(Feature.WEB_MVC.indicatorClassName()::equals)) {
      context.setClassLoader(loader);
      var registrar = new ApplicationDiagnosticsMXBeanRegistrar(admin, context);
      registrar.afterPropertiesSet();
      try {
        assertThat(server.isRegistered(diagnosticName(admin, "Mappings"))).isFalse();
        assertThat(server.isRegistered(diagnosticName(admin, "Environment"))).isTrue();
        assertThat(server.isRegistered(diagnosticName(admin, "Startup"))).isTrue();
      }
      finally {
        registrar.destroy();
      }
    }
  }

  @Test
  void rejectsTheRemovedPropertySourcesConfigurationValue() throws Exception {
    var admin = new ObjectName("diagnostics.test:type=Console,name=obsoleteSetting");
    try (var context = new GenericApplicationContext()) {
      context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test", Map.of(
              "app.console.diagnostics", "property-sources")));
      assertThatExceptionOfType(BindException.class)
              .isThrownBy(() -> new ApplicationDiagnosticsMXBeanRegistrar(admin, context))
              .withMessageContaining("app.console.diagnostics");
    }
  }

  private static ObjectName diagnosticName(ObjectName admin, String name) throws Exception {
    return new ObjectName("diagnostics.test:type=Diagnostic,name=" + name
            + ",application=" + ObjectName.quote(admin.getCanonicalName()));
  }
}
