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

package infra.http.server;

import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.UnixDomainSocketAddress;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;

class ServerHttpRequestTests {

  private final ServerHttpRequest request = mock(ServerHttpRequest.class, CALLS_REAL_METHODS);

  @Test
  void typedAccessorsReturnMatchingAddresses() {
    var local = new InetSocketAddress("127.0.0.1", 8080);
    var remote = UnixDomainSocketAddress.of("peer.sock");
    given(request.getLocalAddress()).willReturn(local);
    given(request.getRemoteAddress()).willReturn(remote);

    assertThat(request.getLocalAddress(InetSocketAddress.class)).isSameAs(local);
    assertThat(request.getRemoteAddress(UnixDomainSocketAddress.class)).isSameAs(remote);
  }

  @Test
  void typedAccessorsRejectIncompatibleAddresses() {
    var address = UnixDomainSocketAddress.of("peer.sock");
    given(request.getLocalAddress()).willReturn(address);
    given(request.getRemoteAddress()).willReturn(address);

    assertThatIllegalStateException().isThrownBy(() -> request.getLocalAddress(InetSocketAddress.class))
            .withMessageContaining("Local address", InetSocketAddress.class.getName());
    assertThatIllegalStateException().isThrownBy(() -> request.getRemoteAddress(InetSocketAddress.class))
            .withMessageContaining("Remote address", InetSocketAddress.class.getName());
  }

}
