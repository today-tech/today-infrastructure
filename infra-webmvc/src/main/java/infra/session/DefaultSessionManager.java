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

package infra.session;

import org.jspecify.annotations.Nullable;

import infra.util.Assert;
import infra.util.StringUtils;
import infra.web.ServerHttpExchange;

/**
 * Default implementation of {@link SessionManager} that coordinates session
 * storage and the exchange of session identifiers with clients.
 *
 * <p>The {@link SessionRepository} is responsible for creating, storing,
 * retrieving, and removing sessions, including expiration checks. The
 * {@link SessionIdResolver} resolves identifiers from incoming requests and
 * sends newly created identifiers to clients.
 *
 * <p>Request-based lookup uses {@link SessionRepository#retrieveSession(String)}
 * to record client activity, whereas identifier-based lookup uses
 * {@link SessionRepository#findSession(String)} to avoid refreshing idle timeouts.
 * New sessions are registered with the repository before their identifiers are
 * sent to clients.
 *
 * @author <a href="https://github.com/TAKETODAY">Harry Yang</a>
 * @see SessionRepository
 * @see SessionIdResolver
 * @since 1.0
 */
public class DefaultSessionManager implements SessionManager {

  private SessionIdResolver sessionIdResolver;

  private SessionRepository sessionRepository;

  /**
   * Create a session manager backed by the given repository and identifier resolver.
   *
   * @param sessionRepository the repository used to manage session state
   * @param sessionIdResolver the identifier resolver, or {@code null} to use
   * a default {@link CookieSessionIdResolver}
   */
  public DefaultSessionManager(SessionRepository sessionRepository, @Nullable SessionIdResolver sessionIdResolver) {
    if (sessionIdResolver == null) {
      sessionIdResolver = new CookieSessionIdResolver();
    }

    setSessionRepository(sessionRepository);
    setSessionIdResolver(sessionIdResolver);
  }

  /**
   * Set the repository used to store and retrieve sessions.
   *
   * @param sessionRepository the session repository to use (never {@code null})
   */
  public void setSessionRepository(SessionRepository sessionRepository) {
    Assert.notNull(sessionRepository, "sessionRepository is required");
    this.sessionRepository = sessionRepository;
  }

  /**
   * Set the strategy used to resolve and send session identifiers.
   *
   * @param sessionIdResolver the identifier resolver to use (never {@code null})
   */
  public void setSessionIdResolver(SessionIdResolver sessionIdResolver) {
    Assert.notNull(sessionIdResolver, "sessionIdResolver is required");
    this.sessionIdResolver = sessionIdResolver;
  }

  @Override
  public Session createSession(ServerHttpExchange exchange) {
    Session session = sessionRepository.createSession();
    sessionRepository.saveOrUpdate(session);
    sessionIdResolver.setSessionId(exchange, session.getId());
    return session;
  }

  /**
   * Change the current session identifier and send the new identifier to the client.
   */
  @Override
  public String changeSessionId(ServerHttpExchange exchange) {
    Session session = exchange.getSession(false);
    if (session != null) {
      String sessionId = session.changeSessionId();
      sessionIdResolver.setSessionId(exchange, sessionId);
      return sessionId;
    }
    throw new IllegalStateException("there is no session associated with the request");
  }

  @Override
  public @Nullable Session getSession(@Nullable String sessionId) {
    if (StringUtils.hasText(sessionId)) {
      return sessionRepository.findSession(sessionId);
    }
    return null;
  }

  @Override
  public String[] getSessionIds() {
    return sessionRepository.getIdentifiers();
  }

  @Override
  public boolean invalidateSession(@Nullable String sessionId) {
    Session session = getSession(sessionId);
    return session != null && sessionRepository.remove(session.getId()) != null;
  }

  @Override
  public Session getSession(ServerHttpExchange exchange) {
    return getSession(exchange, true);
  }

  @Override
  public @Nullable Session getSession(ServerHttpExchange exchange, boolean create) {
    String sessionId = sessionIdResolver.getSessionId(exchange);
    if (StringUtils.hasText(sessionId)) {
      Session session = sessionRepository.retrieveSession(sessionId);
      if (session == null && create) {
        // create a new session
        session = createSession(exchange);
      }
      return session;
    }
    else if (create) {
      // no session id
      // create a new session
      return createSession(exchange);
    }
    return null;
  }

}
