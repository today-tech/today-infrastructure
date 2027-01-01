/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

// Modifications Copyright 2017 - 2027 the TODAY authors.

package infra.test.web.mock.setup;

import org.jspecify.annotations.Nullable;

import infra.session.Session;
import infra.session.SessionIdResolver;
import infra.test.web.mock.request.MockRequestCustomizer;
import infra.web.mock.MockSession;
import infra.web.mock.api.MockContext;

/**
 * Reuse the session created by a previous MockMvc request until it expires or
 * is invalidated. Apply a fresh configurer to each independent client.
 *
 * @author Rossen Stoyanchev
 * @since 1.0
 */
public final class SharedHttpSessionConfigurer implements MockMvcConfigurer {

  private @Nullable Session session;

  /**
   * Create a configurer for a sequence of requests sharing one session.
   */
  public static SharedHttpSessionConfigurer sharedHttpSession() {
    return new SharedHttpSessionConfigurer();
  }

  @Override
  public void afterConfigurerAdded(ConfigurableMockMvcBuilder<?> builder) {
    builder.alwaysDo(result -> {
      Session current = result.getExchange().getSession(false);
      if (current != null) {
        result.getRequest().setSession(current);
      }
      else {
        current = result.getRequest().getSession(false);
      }
      this.session = current;
    });
  }

  @Override
  public MockRequestCustomizer beforeMockMvcCreated(ConfigurableMockMvcBuilder<?> builder, MockContext mockContext) {
    return (request, exchange) -> {
      Session previous = this.session;
      if (previous == null || previous.isExpired() || previous instanceof MockSession mock && mock.isInvalid()) {
        return;
      }
      if (request.getSession(false) == null && exchange.getSession(false) == null) {
        request.setSession(previous);
        // The configured MVC session manager resolves sessions by id, independently of MockRequest.
        exchange.setAttribute(SessionIdResolver.WRITTEN_SESSION_ID_ATTR, previous.getId());
      }
    };
  }

}
