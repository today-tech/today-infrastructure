/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

// Modifications Copyright 2017 - 2027 the TODAY authors.

package infra.test.context.observation;

import org.jspecify.annotations.Nullable;

import infra.core.Conventions;
import infra.test.context.TestContext;
import infra.test.context.support.AbstractTestExecutionListener;
import io.micrometer.observation.ObservationRegistry;
import io.micrometer.observation.contextpropagation.ObservationThreadLocalAccessor;

/**
 * Use the test application context's {@link ObservationRegistry} for context
 * propagation during a test method, restoring the previous registry afterwards.
 * The accessor is global: tests using different registries should not run concurrently.
 *
 * @author Marcin Grzejszczak
 * @author Sam Brannen
 * @since 1.0
 */
public final class MicrometerObservationRegistryTestExecutionListener extends AbstractTestExecutionListener {

  /**
   * Run after dependency injection and before the after-mode dirties-context listener.
   */
  public static final int ORDER = 2500;

  private static final String PREVIOUS_REGISTRY = Conventions.getQualifiedAttributeName(
          MicrometerObservationRegistryTestExecutionListener.class, "previousObservationRegistry");

  private static final @Nullable String dependencyError = checkDependencies();

  /**
   * Create the listener, allowing TestContext to skip it when Micrometer is unavailable.
   */
  public MicrometerObservationRegistryTestExecutionListener() {
    if (dependencyError != null) {
      throw new NoClassDefFoundError(dependencyError);
    }
  }

  private static @Nullable String checkDependencies() {
    ClassLoader loader = MicrometerObservationRegistryTestExecutionListener.class.getClassLoader();
    try {
      Class.forName("io.micrometer.context.ThreadLocalAccessor", false, loader);
      Class<?> accessor = Class.forName("io.micrometer.observation.contextpropagation.ObservationThreadLocalAccessor",
              false, loader);
      accessor.getMethod("getObservationRegistry");
      return null;
    }
    catch (ReflectiveOperationException | LinkageError ex) {
      return "Micrometer test support requires micrometer-observation and context-propagation: " + ex;
    }
  }

  @Override
  public int getOrder() {
    return ORDER;
  }

  @Override
  public void beforeTestMethod(TestContext testContext) {
    if (!testContext.hasApplicationContext()) {
      return;
    }
    testContext.getApplicationContext().getBeanProvider(ObservationRegistry.class).ifAvailable(registry -> {
      ObservationThreadLocalAccessor accessor = ObservationThreadLocalAccessor.getInstance();
      testContext.setAttribute(PREVIOUS_REGISTRY, accessor.getObservationRegistry());
      accessor.setObservationRegistry(registry);
    });
  }

  @Override
  public void afterTestMethod(TestContext testContext) {
    if (testContext.removeAttribute(PREVIOUS_REGISTRY) instanceof ObservationRegistry previous) {
      ObservationThreadLocalAccessor.getInstance().setObservationRegistry(previous);
    }
  }

}
