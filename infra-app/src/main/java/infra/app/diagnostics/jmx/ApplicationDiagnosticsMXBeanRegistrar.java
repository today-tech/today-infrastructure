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

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import javax.management.MBeanServer;
import javax.management.ObjectName;
import javax.management.StandardMBean;

import infra.app.context.event.ApplicationReadyEvent;
import infra.app.context.event.ApplicationStartedEvent;
import infra.beans.factory.DisposableBean;
import infra.beans.factory.InitializingBean;
import infra.context.ApplicationEvent;
import infra.context.ConfigurableApplicationContext;
import infra.context.event.GenericApplicationListener;
import infra.core.PriorityOrdered;
import infra.core.ResolvableType;
import infra.util.ClassUtils;

/**
 * Registers read-only application diagnostics with the platform MBean server.
 * Intended for use by application admin auto-configuration.
 *
 * @author <a href="https://github.com/TAKETODAY">海子 Yang</a>
 * @since 1.0
 */
public final class ApplicationDiagnosticsMXBeanRegistrar
        implements GenericApplicationListener, PriorityOrdered, InitializingBean, DisposableBean {

  private final ObjectName adminName;

  private final ConfigurableApplicationContext context;

  private final MBeanServer server = ManagementFactory.getPlatformMBeanServer();

  private final List<ObjectName> registrations = new ArrayList<>();

  private final Set<DiagnosticType> diagnostics;

  private volatile boolean ready;

  private final ConditionsReportMXBeanImpl conditions = new ConditionsReportMXBeanImpl();

  private final StartupMXBeanImpl startup = new StartupMXBeanImpl();

  /**
   * Create a registrar for the diagnostics associated with an application admin MXBean.
   *
   * @param adminName the application admin MXBean's object name
   * @param context the application context to diagnose
   */
  public ApplicationDiagnosticsMXBeanRegistrar(ObjectName adminName, ConfigurableApplicationContext context) {
    this.adminName = adminName;
    this.context = context;
    this.diagnostics = DiagnosticType.enabledIn(context.getEnvironment());
  }

  @Override
  public void afterPropertiesSet() throws Exception {
    try {
      register("Beans", BeansMXBean.class, new BeansMXBeanImpl(this.context, () -> isAvailable(DiagnosticType.BEANS)));
      register("Conditions", ConditionsReportMXBean.class, this.conditions);
      register("Environment", EnvironmentMXBean.class, new EnvironmentMXBeanImpl(this.context.getEnvironment(), () -> isAvailable(DiagnosticType.ENVIRONMENT)));
      register("Startup", StartupMXBean.class, this.startup);
      register("ScheduledTasks", ScheduledTasksMXBean.class, new ScheduledTasksMXBeanImpl(this.context, () -> isAvailable(DiagnosticType.SCHEDULED_TASKS)));

      if (ClassUtils.isPresent("infra.web.handler.method.RequestMappingInfoHandlerMapping", this.context.getClassLoader())) {
        register("Mappings", MappingsMXBean.class,
                new MappingsMXBeanImpl(this.context, () -> isAvailable(DiagnosticType.MAPPINGS)));
      }
    }
    catch (Exception ex) {
      try {
        destroy();
      }
      catch (Exception cleanupFailure) {
        ex.addSuppressed(cleanupFailure);
      }
      throw ex;
    }
  }

  private <T> void register(String name, Class<T> contract, T implementation) throws Exception {
    ObjectName objectName = new ObjectName(this.adminName.getDomain() + ":type=Diagnostic,application="
            + ObjectName.quote(this.adminName.getCanonicalName()) + ",name=" + name);
    this.server.registerMBean(new StandardMBean(implementation, contract, true), objectName);
    this.registrations.add(objectName);
  }

  @Override
  public int getOrder() {
    return HIGHEST_PRECEDENCE;
  }

  @Override
  public boolean supportsAsyncExecution() {
    return false;
  }

  @Override
  public boolean supportsEventType(ResolvableType eventType) {
    Class<?> type = eventType.getRawClass();
    return type != null && (ApplicationStartedEvent.class.isAssignableFrom(type)
            || ApplicationReadyEvent.class.isAssignableFrom(type));
  }

  @Override
  public void onApplicationEvent(ApplicationEvent event) {
    if (event instanceof ApplicationStartedEvent started && started.getApplicationContext() == this.context
            && this.diagnostics.contains(DiagnosticType.STARTUP)) {
      this.startup.started(started.getTimeTaken());
    }
    else if (event instanceof ApplicationReadyEvent readyEvent && readyEvent.getApplicationContext() == this.context) {
      if (this.diagnostics.contains(DiagnosticType.CONDITIONS)) {
        this.conditions.capture(this.context);
      }
      if (this.diagnostics.contains(DiagnosticType.STARTUP)) {
        this.startup.capture(readyEvent.getTimeTaken(), this.context.getApplicationStartup());
      }
      this.ready = true;
    }
  }

  private boolean isAvailable(DiagnosticType diagnostic) {
    return this.ready && this.diagnostics.contains(diagnostic);
  }

  @Override
  public void destroy() throws Exception {
    this.ready = false;
    this.startup.clear();
    this.conditions.clear();
    Exception failure = null;
    for (int i = this.registrations.size() - 1; i >= 0; i--) {
      try {
        this.server.unregisterMBean(this.registrations.get(i));
        this.registrations.remove(i);
      }
      catch (Exception ex) {
        if (failure == null) {
          failure = ex;
        }
        else {
          failure.addSuppressed(ex);
        }
      }
    }
    if (failure != null) {
      throw failure;
    }
  }

}
