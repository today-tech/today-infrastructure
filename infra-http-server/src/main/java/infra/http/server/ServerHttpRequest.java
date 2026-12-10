/*
 * Copyright 2002-present the original author or authors.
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

// Modifications Copyright 2017 - 2026 the TODAY authors.

package infra.http.server;

import java.net.SocketAddress;

import infra.http.HttpInputMessage;
import infra.http.HttpRequest;
import infra.util.Assert;

/**
 * Represents a server-side HTTP request.
 *
 * @author Arjen Poutsma
 * @author Rossen Stoyanchev
 * @author <a href="https://github.com/TAKETODAY">海子 Yang</a>
 * @since 1.0
 */
public interface ServerHttpRequest extends HttpRequest, HttpInputMessage {

  /**
   * Return the local address on which the request was received.
   * The address type depends on the transport. A request wrapper may expose
   * an address resolved from trusted proxy information instead.
   *
   * @return the local address (never {@code null})
   * @throws IllegalStateException if the transport did not provide a local address
   */
  SocketAddress getLocalAddress();

  /**
   * Return the local address as the specified type.
   *
   * @param addressType the expected address type
   * @param <T> the expected address type
   * @return the local address (never {@code null})
   * @throws IllegalArgumentException if {@code addressType} is {@code null}
   * @throws IllegalStateException if the local address is unavailable or is not
   * an instance of the specified type
   * @see #getLocalAddress()
   */
  @SuppressWarnings("unchecked")
  default <T extends SocketAddress> T getLocalAddress(Class<T> addressType) {
    Assert.notNull(addressType, "Address type is required");
    SocketAddress address = getLocalAddress();
    if (addressType.isInstance(address)) {
      return (T) address;
    }
    throw new IllegalStateException("Local address is not of type " + addressType.getName());
  }

  /**
   * Return the remote address associated with the request.
   * The address type depends on the transport. A request wrapper may expose
   * an address resolved from trusted proxy information instead.
   * For a Unix domain socket, an unnamed peer can be represented by an
   * address with an empty path.
   *
   * @return the remote address (never {@code null})
   * @throws IllegalStateException if the transport did not provide a remote address
   */
  SocketAddress getRemoteAddress();

  /**
   * Return the remote address as the specified type.
   *
   * @param addressType the expected address type
   * @param <T> the expected address type
   * @return the remote address (never {@code null})
   * @throws IllegalArgumentException if {@code addressType} is {@code null}
   * @throws IllegalStateException if the remote address is unavailable or is not
   * an instance of the specified type
   * @see #getRemoteAddress()
   */
  @SuppressWarnings("unchecked")
  default <T extends SocketAddress> T getRemoteAddress(Class<T> addressType) {
    Assert.notNull(addressType, "Address type is required");
    SocketAddress address = getRemoteAddress();
    if (addressType.isInstance(address)) {
      return (T) address;
    }
    throw new IllegalStateException("Remote address is not of type " + addressType.getName());
  }

}
