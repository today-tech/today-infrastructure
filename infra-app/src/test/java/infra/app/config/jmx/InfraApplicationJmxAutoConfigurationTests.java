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

package infra.app.config.jmx;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.management.ManagementFactory;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.management.InstanceNotFoundException;
import javax.management.MBeanAttributeInfo;
import javax.management.MBeanOperationInfo;
import javax.management.MBeanServer;
import javax.management.MalformedObjectNameException;
import javax.management.ObjectInstance;
import javax.management.ObjectName;
import javax.management.openmbean.CompositeData;
import javax.management.openmbean.TabularData;

import infra.app.ApplicationType;
import infra.app.builder.ApplicationBuilder;
import infra.app.context.metrics.buffering.BufferingApplicationStartup;
import infra.beans.factory.BeanFactoryUtils;
import infra.beans.factory.NoSuchBeanDefinitionException;
import infra.context.ConfigurableApplicationContext;
import infra.context.annotation.Bean;
import infra.context.annotation.Configuration;
import infra.context.annotation.Lazy;
import infra.context.condition.ConditionalOnProperty;
import infra.core.env.CompositePropertySource;
import infra.core.env.MapPropertySource;
import infra.core.env.PropertySource;
import infra.core.metrics.ApplicationStartup;
import infra.core.metrics.jfr.FlightRecorderApplicationStartup;
import infra.http.HttpMethod;
import infra.scheduling.annotation.EnableScheduling;
import infra.scheduling.annotation.Scheduled;
import infra.test.context.runner.AutoConfigurations;
import infra.jmx.export.MBeanExporter;
import infra.test.context.runner.ApplicationContextRunner;
import infra.web.handler.method.RequestMappingHandlerMapping;
import infra.web.handler.method.RequestMappingInfo;
import infra.web.server.context.WebServerApplicationContext;
import infra.web.server.netty.RandomPortWebServerConfig;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * @author <a href="https://github.com/TAKETODAY">Harry Yang</a>
 * @since 1.0
 */
class InfraApplicationJmxAutoConfigurationTests {

  private static final String ENABLE_CONSOLE_PROP = "app.console.enabled=true";

  private static final String DEFAULT_JMX_NAME = "infra.app:type=Console,name=InfraApplication";

  private final MBeanServer server = ManagementFactory.getPlatformMBeanServer();

  private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
          .withConfiguration(AutoConfigurations.of(infra.app.config.jmx.InfraApplicationJmxAutoConfiguration.class));

  @Test
  void notRegisteredWhenThereAreNoMBeanExporter() {
    this.contextRunner.withPropertyValues(ENABLE_CONSOLE_PROP).run((context) -> {
      ObjectName objectName = createDefaultObjectName();
      ObjectInstance objectInstance = this.server.getObjectInstance(objectName);
      assertThat(objectInstance).as("Lifecycle bean should have been registered").isNotNull();
    });
  }

  @Test
  void notRegisteredByDefaultWhenThereAreMultipleMBeanExporters() {
    this.contextRunner.withUserConfiguration(MultipleMBeanExportersConfiguration.class)
            .run((context) -> assertThatExceptionOfType(InstanceNotFoundException.class)
                    .isThrownBy(() -> this.server.getObjectInstance(createDefaultObjectName())));
  }

  @Test
  void registeredWithPropertyWhenThereAreMultipleMBeanExporters() {
    this.contextRunner.withUserConfiguration(MultipleMBeanExportersConfiguration.class)
            .withPropertyValues(ENABLE_CONSOLE_PROP)
            .run((context) -> {
              ObjectName objectName = createDefaultObjectName();
              ObjectInstance objectInstance = this.server.getObjectInstance(objectName);
              assertThat(objectInstance).as("Lifecycle bean should have been registered").isNotNull();
            });
  }

  @Test
  void registerWithCustomJmxNameWhenThereAreMultipleMBeanExporters() {
    String customJmxName = "org.acme:name=FooBar";
    this.contextRunner.withUserConfiguration(MultipleMBeanExportersConfiguration.class)
            .withSystemProperties("app.console.jmx-name=" + customJmxName)
            .withPropertyValues(ENABLE_CONSOLE_PROP)
            .run((context) -> {
              try {
                this.server.getObjectInstance(createObjectName(customJmxName));
              }
              catch (InstanceNotFoundException ex) {
                fail("Console MBean should have been exposed with custom name");
              }
              assertThatExceptionOfType(InstanceNotFoundException.class)
                      .isThrownBy(() -> this.server.getObjectInstance(createDefaultObjectName()));
            });
  }

  @Test
  void registerWithSimpleWebApp() throws Exception {
    try (ConfigurableApplicationContext context = new ApplicationBuilder().sources(RandomPortWebServerConfig.class,
                    MultipleMBeanExportersConfiguration.class, infra.app.config.jmx.InfraApplicationJmxAutoConfiguration.class)
            .run("--" + ENABLE_CONSOLE_PROP)) {
      assertThat(context).isInstanceOf(WebServerApplicationContext.class);
      assertThat(this.server.getAttribute(createDefaultObjectName(), "EmbeddedWebApplication"))
              .isEqualTo(Boolean.TRUE);
      int expected = ((WebServerApplicationContext) context).getWebServer().getPort();
      String actual = getProperty(createDefaultObjectName(), "local.server.port");
      assertThat(actual).isEqualTo(String.valueOf(expected));
    }
  }

  @Test
  void adminBeanReportsReadinessAndCanCloseTheApplication() throws Exception {
    ObjectName name = new ObjectName("infra.app:type=Console,name=ShutdownTest");
    var builder = new ApplicationBuilder(infra.app.config.jmx.InfraApplicationJmxAutoConfiguration.class)
            .type(ApplicationType.NORMAL).registerShutdownHook(false);
    try (var context = builder.run("--" + ENABLE_CONSOLE_PROP, "--app.console.jmx-name=" + name)) {
      assertThat(this.server.getAttribute(name, "Ready")).isEqualTo(true);
      assertThat(this.server.getAttribute(name, "EmbeddedWebApplication")).isEqualTo(false);
      assertThat(this.server.getAttribute(diagnosticName(name, "Conditions"), "ConditionsReportData")).isNull();
      assertThat(this.server.getAttribute(diagnosticName(name, "Beans"), "BeansSnapshotData")).isNull();
      assertThat(this.server.getAttribute(diagnosticName(name, "Environment"), "PropertySourcesCatalogData")).isNull();
      assertThat(this.server.getAttribute(diagnosticName(name, "Startup"), "StartupData")).isNull();
      assertThat(this.server.getAttribute(diagnosticName(name, "Startup"), "StartupTimelineData")).isNull();
      assertThat(context.getApplicationStartup()).isSameAs(ApplicationStartup.DEFAULT);
      assertThat(this.server.getAttribute(diagnosticName(name, "ScheduledTasks"), "ScheduledTasksData")).isNull();
      assertThat(this.server.getAttribute(diagnosticName(name, "Mappings"), "MappingsData")).isNull();
      assertThat(findPropertySourcesData(name, "app.console.enabled")).isNull();

      var info = this.server.getMBeanInfo(name);
      assertThat(info.getAttributes()).extracting(MBeanAttributeInfo::getName)
              .containsExactlyInAnyOrder("Ready", "EmbeddedWebApplication");
      assertThat(info.getOperations()).extracting(MBeanOperationInfo::getName)
              .containsExactlyInAnyOrder("getProperty", "shutdown");

      this.server.invoke(name, "shutdown", new Object[0], new String[0]);

      assertThat(context.isActive()).isFalse();
      assertThat(this.server.isRegistered(name)).isFalse();
      assertThat(this.server.isRegistered(diagnosticName(name, "Conditions"))).isFalse();
      assertThat(this.server.isRegistered(diagnosticName(name, "Beans"))).isFalse();
      assertThat(this.server.isRegistered(diagnosticName(name, "Environment"))).isFalse();
      assertThat(this.server.isRegistered(diagnosticName(name, "Startup"))).isFalse();
      assertThat(this.server.isRegistered(diagnosticName(name, "ScheduledTasks"))).isFalse();
      assertThat(this.server.isRegistered(diagnosticName(name, "Mappings"))).isFalse();
    }
  }

  @Test
  void reportsActualConditionOutcomesAfterStartupWhenEnabled() throws Exception {
    ObjectName name = new ObjectName("infra.app:type=Console,name=ConditionsTest");
    var builder = new ApplicationBuilder(InfraApplicationJmxAutoConfiguration.class, ReportConfiguration.class)
            .type(ApplicationType.NORMAL).registerShutdownHook(false);
    try (var context = builder.run("--" + ENABLE_CONSOLE_PROP, "--app.console.jmx-name=" + name,
            "--app.console.diagnostics=conditions", "--test.conditions.feature=true")) {
      assertThat(context.containsBean("available")).isTrue();
      assertThat(context.containsBean("skipped")).isFalse();
      assertThat(this.server.getAttribute(diagnosticName(name, "Beans"), "BeansSnapshotData")).isNull();
      assertThat(findPropertySourcesData(name, "test.conditions.feature")).isNull();
      var data = (CompositeData) this.server.getAttribute(diagnosticName(name, "Conditions"), "ConditionsReportData");
      var descriptor = (CompositeData) tableValue(data, "contexts", context.getId());
      assertThat(descriptor.get("parentId")).isNull();
      var positive = (CompositeData[]) tableValue(descriptor, "positiveMatches", ReportConfiguration.class.getName() + "#available");
      assertThat(positive).anySatisfy(entry -> {
        assertThat((String) entry.get("condition")).endsWith(".OnPropertyCondition");
        assertThat((String) entry.get("message")).contains("test.conditions.feature");
      });
      var negative = (CompositeData) tableValue(descriptor, "negativeMatches", ReportConfiguration.class.getName() + "#skipped");
      assertThat((CompositeData[]) negative.get("notMatched")).anySatisfy(entry ->
              assertThat((String) entry.get("message")).contains("test.conditions.missing"));
      assertThat((CompositeData[]) negative.get("matched")).isEmpty();
      assertThat((String[]) descriptor.get("exclusions")).isNotNull();
      assertThat((String[]) descriptor.get("unconditionalClasses")).isNotNull();
    }
    assertThat(this.server.isRegistered(name)).isFalse();
  }

  @Test
  void exposesBeanMetadataAndRefreshesTheSnapshotWithoutInitializingLazyBeans() throws Exception {
    ObjectName name = new ObjectName("infra.app:type=Console,name=BeansTest");
    var builder = new ApplicationBuilder(InfraApplicationJmxAutoConfiguration.class, BeansConfiguration.class)
            .type(ApplicationType.NORMAL).registerShutdownHook(false);
    try (var context = builder.run("--" + ENABLE_CONSOLE_PROP, "--app.console.jmx-name=" + name,
            "--app.console.diagnostics=beans,conditions")) {
      var factory = context.getBeanFactory();
      assertThat(factory.containsSingleton("lazyBean")).isFalse();
      assertThat(this.server.getAttribute(diagnosticName(name, "Conditions"), "ConditionsReportData")).isNotNull();
      assertThat(findPropertySourcesData(name, "app.console.enabled")).isNull();

      var beansName = diagnosticName(name, "Beans");
      var data = (CompositeData) this.server.getAttribute(beansName, "BeansSnapshotData");
      assertThat(((TabularData) data.get("contexts")).size()).isEqualTo(1);
      var descriptor = (CompositeData) tableValue(data, "contexts", context.getId());
      assertThat(descriptor.get("parentId")).isNull();
      assertThat(tableValue(descriptor, "beans", "lazyBean")).isNull();
      var consumer = (CompositeData) tableValue(descriptor, "beans", "consumer");
      assertThat((String[]) consumer.get("dependencies")).contains("dependency");
      var dependency = (CompositeData) tableValue(descriptor, "beans", "dependency");
      assertThat((String[]) dependency.get("aliases")).containsExactly("dependencyAlias");
      assertThat(factory.containsSingleton("lazyBean")).isFalse();

      factory.registerSingleton("addedAfterStartup", "value");
      context.getBean("lazyBean");
      var refreshedData = (CompositeData) this.server.getAttribute(beansName, "BeansSnapshotData");
      var refreshedContext = (CompositeData) tableValue(refreshedData, "contexts", context.getId());
      assertThat(tableValue(refreshedContext, "beans", "addedAfterStartup")).isNull();
      var lazyBean = (CompositeData) tableValue(refreshedContext, "beans", "lazyBean");
      assertThat(lazyBean.get("scope")).isEqualTo("singleton");
      assertThat(lazyBean.get("type")).isEqualTo(StringBuilder.class.getName());
      assertThat(lazyBean.get("resource")).isEqualTo(BeansConfiguration.class.getName());
    }
  }

  private static @org.jspecify.annotations.Nullable Object tableValue(CompositeData descriptor, String field, String key) {
    var table = (TabularData) descriptor.get(field);
    var row = table.get(new Object[] { key });
    return row == null ? null : row.get("value");
  }

  @Test
  void onlyRegisteredOnceWhenThereIsAChildContext() {
    ApplicationBuilder parentBuilder = new ApplicationBuilder().type(ApplicationType.NORMAL)
            .sources(MultipleMBeanExportersConfiguration.class, infra.app.config.jmx.InfraApplicationJmxAutoConfiguration.class);
    ApplicationBuilder childBuilder = parentBuilder
            .child(MultipleMBeanExportersConfiguration.class, infra.app.config.jmx.InfraApplicationJmxAutoConfiguration.class)
            .type(ApplicationType.NORMAL);
    try (ConfigurableApplicationContext parent = parentBuilder.run("--" + ENABLE_CONSOLE_PROP);
            ConfigurableApplicationContext child = childBuilder.run("--" + ENABLE_CONSOLE_PROP)) {
      BeanFactoryUtils.beanOfType(parent.getBeanFactory(), infra.app.config.jmx.InfraApplicationMXBeanRegistrar.class);
      assertThatExceptionOfType(NoSuchBeanDefinitionException.class).isThrownBy(() -> BeanFactoryUtils
              .beanOfType(child.getBeanFactory(), infra.app.config.jmx.InfraApplicationMXBeanRegistrar.class));
    }
  }

  private ObjectName createDefaultObjectName() {
    return createObjectName(DEFAULT_JMX_NAME);
  }

  private ObjectName createObjectName(String jmxName) {
    try {
      return new ObjectName(jmxName);
    }
    catch (MalformedObjectNameException ex) {
      throw new IllegalStateException("Invalid jmx name " + jmxName, ex);
    }
  }

  private String getProperty(ObjectName objectName, String key) throws Exception {
    return (String) this.server.invoke(objectName, "getProperty", new Object[] { key },
            new String[] { String.class.getName() });
  }

  @Test
  void reportsPropertySourcesInRuntimeOrderWithoutValues(@TempDir Path directory) throws Exception {
    Files.writeString(directory.resolve("application.yml"), """
            app:
              console:
                diagnostics:
                  - environment
            """);
    var base = Files.writeString(directory.resolve("application.properties"), "test.diagnostics.key=base-value\n");
    var profile = Files.writeString(directory.resolve("application-dev.properties"), "\ntest.diagnostics.key=profile-value\n");
    var name = new ObjectName("infra.app:type=Console,name=PropertySourcesTest");
    var builder = new ApplicationBuilder(InfraApplicationJmxAutoConfiguration.class)
            .type(ApplicationType.NORMAL).registerShutdownHook(false);
    try (var context = builder.run("--" + ENABLE_CONSOLE_PROP, "--app.console.jmx-name=" + name,
            "--app.config.location=" + directory.toUri(),
            "--infra.profiles.active=dev", "--test.diagnostics.key=command-value")) {
      assertThat(context.getEnvironment().getProperty("test.diagnostics.key")).isEqualTo("command-value");
      assertThat(this.server.getAttribute(diagnosticName(name, "Beans"), "BeansSnapshotData")).isNull();
      assertThat(this.server.getAttribute(diagnosticName(name, "Conditions"), "ConditionsReportData")).isNull();
      var openReport = findPropertySourcesData(name, "test.diagnostics.key");
      assertThat((String[]) openReport.get("activeProfiles")).containsExactly("dev");
      var summary = (CompositeData) openReport.get("property");
      assertThat(summary.get("source")).isEqualTo("commandLineArgs");
      assertThat(summary.get("value")).isNull();
      var matches = matchingSources(openReport);
      assertThat(matches).hasSize(3);
      assertThat(matches[0].get("name")).isEqualTo("commandLineArgs");
      assertThat(((CompositeData) matches[0].get("property")).get("location")).isNull();
      var profileProperty = (CompositeData) matches[1].get("property");
      assertThat(profileProperty.get("value")).isNull();
      assertThat((String) profileProperty.get("origin")).contains("application-dev.properties");
      var location = (CompositeData) profileProperty.get("location");
      assertThat(Path.of(URI.create((String) location.get("uri")))).isEqualTo(profile);
      assertThat(location.get("line")).isEqualTo(1);
      assertThat(location.get("column")).isEqualTo("test.diagnostics.key=".length());
      var baseLocation = (CompositeData) ((CompositeData) matches[2].get("property")).get("location");
      assertThat(Path.of(URI.create((String) baseLocation.get("uri")))).isEqualTo(base);
      assertThat(baseLocation.get("line")).isEqualTo(0);
      assertThat(openReport.toString()).doesNotContain("base-value", "profile-value", "command-value");
      var missing = findPropertySourcesData(name, "test.diagnostics.missing");
      assertThat(missing.get("property")).isNull();
      assertThat(matchingSources(missing)).isEmpty();
      assertThat((CompositeData[]) missing.get("propertySources")).isNotEmpty();

      var sources = context.getEnvironment().getPropertySources();
      var composite = new CompositePropertySource("test-composite");
      composite.addPropertySource(new MapPropertySource("test-enumerable", java.util.Map.of("test.extra.key", "extra-value")));
      composite.addPropertySource(new PropertySource<Object>("test-non-enumerable") {
        @Override
        public Object getProperty(String name) {
          throw new AssertionError("Catalog must not query property values");
        }
      });
      sources.addFirst(composite);
      var openCatalog = (CompositeData) this.server.getAttribute(diagnosticName(name, "Environment"), "PropertySourcesCatalogData");
      assertThat((String[]) openCatalog.get("activeProfiles")).containsExactly("dev");
      var entries = (CompositeData[]) openCatalog.get("propertySources");
      assertThat(entries).extracting(entry -> entry.get("name"))
              .startsWith("test-composite:test-enumerable", "test-composite:test-non-enumerable")
              .containsSubsequence(matches[0].get("name"), matches[1].get("name"), matches[2].get("name"))
              .doesNotContain("configurationProperties");
      var properties = (TabularData) entries[0].get("properties");
      assertThat(properties.size()).isEqualTo(1);
      var key = properties.get(new Object[] { "test.extra.key" });
      assertThat(((CompositeData) key.get("value")).get("value")).isNull();
      assertThat(entries[1].get("properties")).isNull();
      assertThat(openCatalog.toString()).doesNotContain("base-value", "profile-value", "command-value", "extra-value");
    }
  }

  @Test
  void readsEffectiveValuesSeparatelyFromSourceReports() throws Exception {
    var name = new ObjectName("infra.app:type=Console,name=PropertyValuesTest");
    var builder = new ApplicationBuilder(InfraApplicationJmxAutoConfiguration.class)
            .type(ApplicationType.NORMAL).registerShutdownHook(false)
            .properties("example.endpoint=default-value");
    try (var context = builder.run("--" + ENABLE_CONSOLE_PROP, "--app.console.jmx-name=" + name,
            "--app.console.diagnostics=environment",
            "--example.host=localhost", "--example.endpoint=http://${example.host}:8080", "--example.empty=")) {
      var report = findPropertySourcesData(name, "example.endpoint");
      assertThat(report.toString()).doesNotContain("localhost", "default-value");
      assertThat(matchingSources(report)).extracting(source -> source.get("name"))
              .containsExactly("commandLineArgs", "defaultProperties");
      assertThat(getProperty(name, "example.endpoint")).isEqualTo("http://localhost:8080");
      assertThat(getProperty(name, "example.empty")).isEmpty();
      assertThat(getProperty(name, "example.missing")).isNull();
      assertThat(this.server.getAttribute(diagnosticName(name, "Environment"), "PropertySourcesCatalogData").toString())
              .doesNotContain("localhost", "default-value");
    }
  }

  private static CompositeData[] matchingSources(CompositeData report) {
    return java.util.Arrays.stream((CompositeData[]) report.get("propertySources"))
            .filter(source -> source.get("property") != null)
            .toArray(CompositeData[]::new);
  }

  @Test
  void exposesStartupTimingsAndRegisteredTasks() throws Exception {
    var name = new ObjectName("infra.app:type=Console,name=StartupAndSchedulingTest");
    var builder = new ApplicationBuilder(InfraApplicationJmxAutoConfiguration.class, SchedulingConfiguration.class)
            .type(ApplicationType.NORMAL).registerShutdownHook(false);
    try (var context = builder.run("--" + ENABLE_CONSOLE_PROP, "--app.console.jmx-name=" + name,
            "--app.console.diagnostics=startup,scheduled-tasks")) {
      var startup = (CompositeData) this.server.getAttribute(diagnosticName(name, "Startup"), "StartupData");
      long started = (Long) startup.get("startedMillis");
      long ready = (Long) startup.get("readyMillis");
      assertThat(started).isNotNegative();
      assertThat(ready).isGreaterThanOrEqualTo(started);
      assertThat(startup.get("afterRefreshMillis")).isEqualTo(ready - started);

      assertThat(context.getApplicationStartup()).isInstanceOf(BufferingApplicationStartup.class);
      var startupName = diagnosticName(name, "Startup");
      var timeline = (CompositeData) this.server.getAttribute(startupName, "StartupTimelineData");
      assertThat((CompositeData[]) timeline.get("events"))
              .extracting(step -> step.get("name")).contains("infra.context.refresh", "infra.context.beans.post-process");
      assertThat(this.server.getAttribute(startupName, "StartupTimelineData")).isEqualTo(timeline);

      var data = (CompositeData) this.server.getAttribute(diagnosticName(name, "ScheduledTasks"), "ScheduledTasksData");
      assertThat((CompositeData[]) data.get("tasks")).singleElement().satisfies(task -> {
        assertThat(task.get("contextId")).isEqualTo(context.getId());
        assertThat((String) task.get("target")).endsWith(".sampleTask");
        assertThat(task.get("type")).isEqualTo("fixed-delay");
        assertThat(task.get("intervalMillis")).isEqualTo(120_000L);
        assertThat(task.get("initialDelayMillis")).isEqualTo(120_000L);
        assertThat(task.get("nextExecution")).isNotNull();
        assertThat(task.get("lastStatus")).isEqualTo("NONE");
        assertThat(task.get("lastExecution")).isNull();
      });
    }
  }

  @Test
  void preservesExplicitApplicationStartupRecorder() throws Exception {
    var name = new ObjectName("infra.app:type=Console,name=CustomStartupRecorderTest");
    var recorder = new FlightRecorderApplicationStartup();
    var builder = new ApplicationBuilder(InfraApplicationJmxAutoConfiguration.class)
            .type(ApplicationType.NORMAL).registerShutdownHook(false)
            .initializers(context -> context.setApplicationStartup(recorder));
    try (var context = builder.run("--" + ENABLE_CONSOLE_PROP, "--app.console.jmx-name=" + name,
            "--app.console.diagnostics=startup")) {
      assertThat(context.getApplicationStartup()).isSameAs(recorder);
      var startupName = diagnosticName(name, "Startup");
      assertThat(this.server.getAttribute(startupName, "StartupData")).isNotNull();
      assertThat(this.server.getAttribute(startupName, "StartupTimelineData")).isNull();
    }
  }

  @Test
  void readsCurrentMvcMappingsAfterRuntimeRegistration() throws Exception {
    var name = new ObjectName("infra.app:type=Console,name=MappingsTest");
    var builder = new ApplicationBuilder(InfraApplicationJmxAutoConfiguration.class, MappingsConfiguration.class)
            .type(ApplicationType.NORMAL).registerShutdownHook(false);
    try (var context = builder.run("--" + ENABLE_CONSOLE_PROP, "--app.console.jmx-name=" + name,
            "--app.console.diagnostics=mappings")) {
      var mapping = context.getBean(RequestMappingHandlerMapping.class);
      var route = RequestMappingInfo.paths("/sample").methods(HttpMethod.GET).params("version=1")
              .headers("X-Mode!=quiet").produces("text/plain").build();
      mapping.registerMapping(route, context.getBean(SampleHandler.class), SampleHandler.class.getMethod("handle", String.class));
      var mappingsName = diagnosticName(name, "Mappings");
      var data = (CompositeData) this.server.getAttribute(mappingsName, "MappingsData");
      assertThat((CompositeData[]) data.get("mappings")).singleElement().satisfies(item -> {
        assertThat(item.get("contextId")).isEqualTo(context.getId());
        assertThat(item.get("mappingBean")).isEqualTo("handlerMapping");
        assertThat((String[]) item.get("patterns")).containsExactly("/sample");
        assertThat((String[]) item.get("methods")).containsExactly("GET");
        assertThat((String[]) item.get("params")).containsExactly("version=1");
        assertThat((String[]) item.get("headers")).containsExactly("X-Mode!=quiet");
        assertThat((String[]) item.get("produces")).containsExactly("text/plain");
        assertThat(item.get("className")).isEqualTo(SampleHandler.class.getName());
        assertThat(item.get("methodName")).isEqualTo("handle");
        assertThat((String[]) item.get("parameterTypes")).containsExactly(String.class.getName());
      });
      mapping.unregisterMapping(route);
      var updated = (CompositeData) this.server.getAttribute(mappingsName, "MappingsData");
      assertThat((CompositeData[]) updated.get("mappings")).isEmpty();
    }
  }

  private CompositeData findPropertySourcesData(ObjectName name, String key) throws Exception {
    return (CompositeData) this.server.invoke(diagnosticName(name, "Environment"), "findPropertySourcesData", new Object[] { key },
            new String[] { String.class.getName() });
  }

  private static ObjectName diagnosticName(ObjectName consoleName, String name) throws MalformedObjectNameException {
    return new ObjectName(consoleName.getDomain() + ":type=Diagnostic,application="
            + ObjectName.quote(consoleName.getCanonicalName()) + ",name=" + name);
  }

  @Configuration(proxyBeanMethods = false)
  static class ReportConfiguration {

    @Bean
    @ConditionalOnProperty(name = "test.conditions.feature", havingValue = "true")
    Object available() {
      return new Object();
    }

    @Bean
    @ConditionalOnProperty(name = "test.conditions.missing")
    Object skipped() {
      return new Object();
    }

  }

  @Configuration(proxyBeanMethods = false)
  static class BeansConfiguration {

    @Bean({ "dependency", "dependencyAlias" })
    String dependency() {
      return "dependency";
    }

    @Bean
    StringBuffer consumer(String dependency) {
      return new StringBuffer(dependency);
    }

    @Bean
    @Lazy
    StringBuilder lazyBean() {
      return new StringBuilder();
    }

  }

  @Configuration(proxyBeanMethods = false)
  static class MultipleMBeanExportersConfiguration {

    @Bean
    MBeanExporter firstMBeanExporter() {
      return new MBeanExporter();
    }

    @Bean
    MBeanExporter secondMBeanExporter() {
      return new MBeanExporter();
    }

  }

  @Configuration(proxyBeanMethods = false)
  @EnableScheduling
  static class SchedulingConfiguration {

    @Scheduled(fixedDelay = 120_000, initialDelay = 120_000)
    void sampleTask() {
    }
  }

  @Configuration(proxyBeanMethods = false)
  static class MappingsConfiguration {

    @Bean
    RequestMappingHandlerMapping handlerMapping() {
      return new RequestMappingHandlerMapping();
    }

    @Bean
    SampleHandler sampleHandler() {
      return new SampleHandler();
    }
  }

  static class SampleHandler {

    public String handle(String value) {
      return value;
    }
  }

}
