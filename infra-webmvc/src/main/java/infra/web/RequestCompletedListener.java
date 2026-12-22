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

package infra.web;

import org.jspecify.annotations.Nullable;

/**
 * Listener notified during HTTP request completion.
 *
 * @author <a href="https://github.com/TAKETODAY">Harry Yang</a>
 * @since 1.0
 */
public interface RequestCompletedListener {

  /**
   * Invoked when exchange handling ends, including when a transport failure
   * aborts the exchange. The response may not yet have been fully sent.
   * <p>{@link DispatcherHandler} logs failures thrown by this callback and
   * continues notifying other listeners. If {@code notHandled} is non-null,
   * a distinct callback failure is added to it as a suppressed exception.
   *
   * @param exchange the current HTTP exchange
   * @param notHandled the unhandled exchange processing failure or transport
   * failure, or {@code null} if there is no such failure
   */
  void requestCompleted(ServerHttpExchange exchange, @Nullable Throwable notHandled);

}
