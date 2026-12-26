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

/**
 * {@link RuntimeHintsRegistrar} implementation that registers a proxy hint for
 * the request-bound {@link Session} dependency registered by
 * {@link WebScopeRegistrar#registerScopes}.
 *
 * <p>The session is injected as a JDK proxy implementing only the declared
 * interface of the injection point. The server exchange uses a concrete
 * delegating implementation and does not require a proxy hint.
 *
 * @author Sam Brannen
 * @since 1.0
 * @see WebScopeRegistrar#registerScopes
 */
class WebScopeRegistrarRuntimeHints implements RuntimeHintsRegistrar {

  @Override
  public void registerHints(RuntimeHints hints, @Nullable ClassLoader classLoader) {
    hints.proxies().registerJdkProxy(builder -> builder.onReachableType(TypeReference.of(WebScopeRegistrar.class))
            .proxiedInterfaces(Session.class));
  }

}
