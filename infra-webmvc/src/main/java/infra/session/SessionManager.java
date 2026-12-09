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

import infra.web.ServerHttpExchange;

/**
 * Central interface for managing HTTP sessions and their lifecycle.
 *
 * <p>Request-based operations associate a session with a {@link ServerHttpExchange},
 * creating a session when requested and recording client activity when an existing
 * session is accessed. Identifier-based operations support administrative lookup,
 * enumeration, and invalidation without extending the session's idle timeout.
 *
 * <p>Session storage and transport of session identifiers are delegated to a
 * {@link SessionRepository} and a {@link SessionIdResolver}, respectively,
 * by the default implementation. Applications are responsible for authorizing
 * administrative session operations and keeping session identifiers confidential.
 *
 * @author <a href="https://github.com/TAKETODAY">Harry Yang</a>
 * @see SessionIdResolver
 * @see SessionRepository
 * @see DefaultSessionManager
 * @since 1.0
 */
public interface SessionManager {

  /**
   * The default bean name for the {@link SessionManager}.
   */
  String BEAN_NAME = "sessionManager";

  /**
   * Create and register a new session and send its identifier to the client
   * through the given exchange, even if a valid session already exists.
   *
   * <p>The caller is responsible for invalidating any previous session when
   * replacing it, for example after successful authentication. This method
   * must be called before the response is committed.
   *
   * @param exchange the current exchange
   * @return the newly created session
   * @see #getSession(ServerHttpExchange, boolean)
   */
  Session createSession(ServerHttpExchange exchange);

  /**
   * Change the identifier of the session associated with the exchange and send
   * the new identifier to the client through the response. The existing session
   * and its attributes are preserved.
   *
   * <p>Call this method before the response is committed. To create a separate
   * session instead, use {@link #createSession(ServerHttpExchange)}.
   *
   * @param exchange the current exchange
   * @return the new session identifier
   * @throws IllegalStateException if no session is associated with the exchange
   * @see Session#changeSessionId()
   */
  String changeSessionId(ServerHttpExchange exchange);

  /**
   * Return the current session associated with the exchange, creating a new
   * session if no valid session exists.
   * <p>Equivalent to {@link #getSession(ServerHttpExchange, boolean)} with
   * {@code create} set to {@code true}.
   *
   * @param exchange the current exchange
   * @return the existing or newly created session
   */
  Session getSession(ServerHttpExchange exchange);

  /**
   * Return the current session associated with the exchange, optionally creating
   * a new one if no valid session exists.
   *
   * <p>Accessing an existing session refreshes its last access time and marks
   * it as accessed by a client. A missing or expired session is replaced only
   * when {@code create} is {@code true}. Session creation must take place before
   * the response is committed so that the new identifier can be sent to the client.
   *
   * @param exchange the current exchange
   * @param create whether to create a session if no valid session exists
   * @return the existing or newly created session, or {@code null} if no valid
   * session exists and creation is disabled
   * @see #getSession(ServerHttpExchange)
   */
  @Nullable
  Session getSession(ServerHttpExchange exchange, boolean create);

  /**
   * Retrieve an existing, unexpired session by ID without refreshing its
   * last access time or marking it as accessed by a client.
   *
   * <p>Suitable for administrative inspection. The lookup may restore a
   * persisted session or discard an expired session, but does not create a new
   * session or send an identifier to a client.
   *
   * @param sessionId the ID of the session to retrieve
   * @return the session, or {@code null} if the identifier is null, blank,
   * unknown, or refers to an expired session
   * @see #getSession(ServerHttpExchange, boolean)
   */
  @Nullable
  Session getSession(@Nullable String sessionId);

  /**
   * Return the identifiers of sessions known to this manager for administrative
   * purposes.
   * <p>The result may include identifiers of persisted or expired sessions.
   * Each identifier should be resolved using {@link #getSession(String)} to
   * determine whether the session is still available. Enumeration does not
   * refresh access times and does not guarantee a consistent snapshot of all
   * active sessions.
   *
   * @return the session identifiers
   */
  String[] getSessionIds();

  /**
   * Invalidate an existing session by ID without refreshing its last access time.
   *
   * <p>This is a server-side operation that invalidates the session and removes
   * its stored state. It does not send an expiration instruction to the client.
   * Missing or expired sessions are treated as no-ops.
   *
   * @param sessionId the session identifier
   * @return {@code true} if an active session was invalidated, or {@code false}
   * if no valid session was found
   * @see Session#invalidate()
   */
  boolean invalidateSession(@Nullable String sessionId);

}
