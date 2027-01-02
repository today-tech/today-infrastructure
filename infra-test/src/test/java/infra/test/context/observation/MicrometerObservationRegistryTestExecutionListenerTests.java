/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

// Modifications Copyright 2017 - 2027 the TODAY authors.

package infra.test.context.observation;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;

import infra.context.support.GenericApplicationContext;
import infra.test.context.CacheAwareContextLoaderDelegate;
import infra.test.context.MergedContextConfiguration;
import infra.test.context.support.DefaultTestContext;
import io.micrometer.observation.ObservationRegistry;
import io.micrometer.observation.contextpropagation.ObservationThreadLocalAccessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ResourceLock("ObservationThreadLocalAccessor")
class MicrometerObservationRegistryTestExecutionListenerTests {

  private final ObservationThreadLocalAccessor accessor = ObservationThreadLocalAccessor.getInstance();

  private final ObservationRegistry original = this.accessor.getObservationRegistry();

  private final MergedContextConfiguration configuration = mock();

  private final CacheAwareContextLoaderDelegate delegate = mock();

  private final DefaultTestContext context = new DefaultTestContext(getClass(), this.configuration, this.delegate);

  private final MicrometerObservationRegistryTestExecutionListener listener = new MicrometerObservationRegistryTestExecutionListener();

  @AfterEach
  void resetRegistry() {
    this.accessor.setObservationRegistry(this.original);
  }

  @Test
  void unavailableContextIsNotLoaded() {
    this.listener.beforeTestMethod(this.context);
    this.listener.afterTestMethod(this.context);
    verify(this.delegate, never()).loadContext(this.configuration);
    assertThat(this.accessor.getObservationRegistry()).isSameAs(this.original);
  }

  @Test
  void contextWithoutRegistryLeavesAccessorUntouched() {
    try (var application = new GenericApplicationContext()) {
      application.refresh();
      given(this.delegate.isContextLoaded(this.configuration)).willReturn(true);
      given(this.delegate.loadContext(this.configuration)).willReturn(application);
      this.listener.beforeTestMethod(this.context);
      assertThat(this.accessor.getObservationRegistry()).isSameAs(this.original);
      assertThat(this.context.hasAttributes()).isFalse();
      this.listener.afterTestMethod(this.context);
      assertThat(this.accessor.getObservationRegistry()).isSameAs(this.original);
    }
  }

  @Test
  void restoresOriginalRegistryEvenAfterContextIsClosed() {
    try (var application = new GenericApplicationContext()) {
      ObservationRegistry registry = ObservationRegistry.create();
      application.registerSingleton("observationRegistry", registry);
      application.refresh();
      given(this.delegate.isContextLoaded(this.configuration)).willReturn(true);
      given(this.delegate.loadContext(this.configuration)).willReturn(application);
      this.listener.beforeTestMethod(this.context);
      assertThat(this.accessor.getObservationRegistry()).isSameAs(registry);
    }
    given(this.delegate.isContextLoaded(this.configuration)).willReturn(false);
    this.listener.afterTestMethod(this.context);
    assertThat(this.accessor.getObservationRegistry()).isSameAs(this.original);
    assertThat(this.context.hasAttributes()).isFalse();
    verify(this.delegate).loadContext(this.configuration);
  }

}
