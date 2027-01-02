/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

// Modifications Copyright 2017 - 2026 the TODAY authors.

package infra.web.context.support;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Proxy;

import infra.aot.hint.JdkProxyHint;
import infra.aot.hint.RuntimeHints;
import infra.aot.hint.RuntimeHintsRegistrar;
import infra.aot.hint.TypeReference;
import infra.aot.hint.predicate.RuntimeHintsPredicates;
import infra.beans.factory.aot.AotServices;
import infra.beans.factory.support.RootBeanDefinition;
import infra.context.support.GenericApplicationContext;
import infra.session.Session;
import infra.util.ClassUtils;
import infra.web.ServerHttpExchange;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link WebScopeRegistrarRuntimeHints}.
 *
 * @author Sam Brannen
 * @since 1.0
 */
class WebScopeRegistrarRuntimeHintsTests {

  private final RuntimeHints hints = new RuntimeHints();

  @BeforeEach
  void registerHints() {
    for (RuntimeHintsRegistrar registrar : AotServices.factories().load(RuntimeHintsRegistrar.class)) {
      registrar.registerHints(this.hints, ClassUtils.getDefaultClassLoader());
    }
  }

  @ParameterizedTest
  @ValueSource(classes = { Session.class, ServerHttpExchange.class })
  void proxyHintIsRegistered(Class<?> proxiedInterface) {
    assertThat(RuntimeHintsPredicates.proxies().forInterfaces(proxiedInterface)).accepts(this.hints);
  }

  @Test
  void proxyHintsAreConditionalOnWebScopeRegistrar() {
    RuntimeHints hints = new RuntimeHints();
    new WebScopeRegistrarRuntimeHints().registerHints(hints, ClassUtils.getDefaultClassLoader());

    assertThat(hints.proxies().jdkProxyHints()).hasSize(2)
            .extracting(JdkProxyHint::getReachableType)
            .containsOnly(TypeReference.of(WebScopeRegistrar.class));
  }

  @Test
  void proxyHintsAreRegisteredForInjectedResolvableDependencies() {
    try (GenericApplicationContext context = new GenericApplicationContext()) {
      WebScopeRegistrar.registerScopes(context.getBeanFactory());
      RootBeanDefinition definition = new RootBeanDefinition(RequestScopedDependencies.class);
      definition.setAutowireMode(RootBeanDefinition.AUTOWIRE_CONSTRUCTOR);
      context.registerBeanDefinition("requestScopedDependencies", definition);
      context.refresh();

      RequestScopedDependencies dependencies = context.getBean(RequestScopedDependencies.class);
      assertThat(Proxy.isProxyClass(dependencies.session.getClass())).isTrue();
      assertThat(RuntimeHintsPredicates.proxies().forInterfaces(dependencies.session.getClass().getInterfaces()))
              .accepts(this.hints);
      assertThat(Proxy.isProxyClass(dependencies.exchange.getClass())).isFalse();
    }
  }

  private record RequestScopedDependencies(Session session, ServerHttpExchange exchange) { }

}
