/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

// Modifications Copyright 2017 - 2026 the TODAY authors.

package infra.web.context.support;

import org.jspecify.annotations.Nullable;

import infra.aot.hint.RuntimeHints;
import infra.aot.hint.RuntimeHintsRegistrar;
import infra.aot.hint.TypeReference;
import infra.session.Session;
import infra.web.ServerHttpExchange;

/**
 * {@link RuntimeHintsRegistrar} implementation that registers proxy hints for
 * the request-bound {@link Session} and {@link ServerHttpExchange} dependencies registered by
 * {@link WebScopeRegistrar#registerScopes}.
 *
 * <p>Each hint describes a JDK proxy implementing only the declared interface
 * of the injection point.
 *
 * @author Sam Brannen
 * @see WebScopeRegistrar#registerScopes
 * @since 1.0
 */
class WebScopeRegistrarRuntimeHints implements RuntimeHintsRegistrar {

  private static final Class<?>[] PROXIED_INTERFACES = { Session.class, ServerHttpExchange.class };

  @Override
  public void registerHints(RuntimeHints hints, @Nullable ClassLoader classLoader) {
    TypeReference reachableType = TypeReference.of(WebScopeRegistrar.class);
    for (Class<?> proxiedInterface : PROXIED_INTERFACES) {
      hints.proxies().registerJdkProxy(builder -> builder.onReachableType(reachableType)
              .proxiedInterfaces(proxiedInterface));
    }
  }

}
