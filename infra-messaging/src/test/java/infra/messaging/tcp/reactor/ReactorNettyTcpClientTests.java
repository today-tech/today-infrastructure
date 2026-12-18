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

/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */
// Modifications Copyright 2017 - 2026 the TODAY authors.

package infra.messaging.tcp.reactor;

import org.junit.jupiter.api.Test;
import reactor.netty.resources.ConnectionProvider;
import reactor.netty.resources.LoopResources;
import reactor.netty.tcp.TcpClient;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import infra.logging.Logger;
import infra.messaging.Message;
import infra.messaging.simp.stomp.StompReactorNettyCodec;
import infra.messaging.tcp.TcpConnection;
import infra.messaging.tcp.TcpConnectionHandler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class ReactorNettyTcpClientTests {

  private final ReactorNettyCodec<String> codec = mock();

  @Test
  void constructorsValidateRequiredArguments() {
    assertThatIllegalArgumentException().isThrownBy(() ->
            new ReactorNettyTcpClient<>(null, 61613, this.codec));
    assertThatIllegalArgumentException().isThrownBy(() ->
            new ReactorNettyTcpClient<>("localhost", 61613, null));
    assertThatIllegalArgumentException().isThrownBy(() ->
            new ReactorNettyTcpClient<>((TcpClient) null, this.codec));
    assertThatIllegalArgumentException().isThrownBy(() ->
            new ReactorNettyTcpClient<>(TcpClient.create(), null));
  }

  @Test
  void externalClientManagesOnlyItsOwnScheduler() {
    TcpClient tcpClient = TcpClient.create();
    ReactorNettyTcpClient<String> client = new ReactorNettyTcpClient<>(tcpClient, this.codec);
    Logger logger = mock();
    client.setLogger(logger);

    assertThat(client.getLogger()).isSameAs(logger);
    assertThat(client.toString()).startsWith("ReactorNettyTcpClient[");

    client.shutdownAsync().join();
    client.shutdownAsync().join();
    TcpConnectionHandler<String> handler = mock();
    CompletableFuture<Void> result = client.connectAsync(handler);

    assertThat(result).isCompletedExceptionally();
    verify(handler).afterConnectFailure(org.mockito.ArgumentMatchers.any(IllegalStateException.class));
  }

  @Test
  void clientConfigurerConstructorAppliesConfigurerAndCanShutdown() {
    boolean[] configured = { false };
    ReactorNettyTcpClient<String> client = new ReactorNettyTcpClient<>(tcpClient -> {
      configured[0] = true;
      return tcpClient;
    }, this.codec);

    assertThat(configured[0]).isTrue();
    client.shutdownAsync().join();
  }

  @Test
  void managedClientCanShutdownWithoutConnecting() {
    ReactorNettyTcpClient<String> client = new ReactorNettyTcpClient<>("localhost", 61613, this.codec);

    client.shutdownAsync().join();

    assertThat(client.connectAsync(mock(TcpConnectionHandler.class))).isCompletedExceptionally();
  }

  @SuppressWarnings("unused")
  private static final class NoOpHandler implements TcpConnectionHandler<String> {

    @Override
    public void afterConnected(TcpConnection<String> connection) { }

    @Override
    public void afterConnectFailure(Throwable ex) { }

    @Override
    public void handleMessage(Message<String> message) { }

    @Override
    public void handleFailure(Throwable ex) { }

    @Override
    public void afterConnectionClosed() { }
  }

  // Regression test adapted from Spring Framework (Rossen Stoyanchev).
  @Test
  void afterConnectionClosedBeforeReconnect() throws Exception {
    CopyOnWriteArrayList<Socket> sockets = new CopyOnWriteArrayList<>();
    try (ServerSocket server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress())) {
      Thread thread = new Thread(() -> runServerHandler(server, sockets));
      thread.setDaemon(true);
      thread.start();

      LoopResources loops = LoopResources.create("test-loop");
      TcpClient tcpClient = TcpClient.create(ConnectionProvider.newConnection())
              .host(server.getInetAddress().getHostAddress()).port(server.getLocalPort()).runOn(loops);
      ReactorNettyTcpClient<byte[]> client = new ReactorNettyTcpClient<>(tcpClient, new StompReactorNettyCodec());
      try {
        TestTcpConnectionHandler handler = new TestTcpConnectionHandler();
        client.connectAsync(handler, attempt -> 10L);
        handler.await();
        assertThat(handler.events.indexOf("closed-1")).as("events: %s", handler.events)
                .isLessThan(handler.events.indexOf("connected-2"));
      }
      finally {
        client.shutdownAsync().get(5, TimeUnit.SECONDS);
        server.close();
        thread.join(5_000);
        for (Socket socket : sockets) {
          socket.close();
        }
        loops.disposeLater(Duration.ZERO, Duration.ofSeconds(5)).block(Duration.ofSeconds(10));
      }
    }
  }

  private static void runServerHandler(ServerSocket server, CopyOnWriteArrayList<Socket> sockets) {
    try {
      try (Socket socket = server.accept()) {
        OutputStream out = socket.getOutputStream();
        for (int i = 0; i < 10; i++) {
          out.write("MESSAGE\ndestination:/a\n\nhello\0".getBytes(StandardCharsets.UTF_8));
        }
        out.flush();
      }
      while (!server.isClosed()) {
        sockets.add(server.accept());
      }
    }
    catch (IOException ex) {
      if (!server.isClosed()) {
        throw new UncheckedIOException(ex);
      }
    }
  }

  private static final class TestTcpConnectionHandler implements TcpConnectionHandler<byte[]> {

    private final CountDownLatch firstCloseLatch = new CountDownLatch(1);

    private final CountDownLatch secondConnectLatch = new CountDownLatch(1);

    private final AtomicInteger connectCount = new AtomicInteger();

    private final AtomicInteger closeCount = new AtomicInteger();

    public final CopyOnWriteArrayList<String> events = new CopyOnWriteArrayList<>();

    void await() throws InterruptedException {
      assertThat(this.firstCloseLatch.await(10, TimeUnit.SECONDS)).isTrue();
      assertThat(this.secondConnectLatch.await(10, TimeUnit.SECONDS)).isTrue();
    }

    @Override
    public void afterConnected(TcpConnection<byte[]> connection) {
      int count = this.connectCount.incrementAndGet();
      this.events.add("connected-" + count);
      if (count == 2) {
        this.secondConnectLatch.countDown();
      }
    }

    @Override
    public void afterConnectFailure(Throwable ex) {
      this.events.add("connectFailure");
    }

    @Override
    public void handleMessage(Message<byte[]> message) {
      // Keep the first close signal queued while the client might reconnect.
      if (this.events.size() == 1) {
        this.events.add("message-" + this.connectCount.get());
        try {
          this.secondConnectLatch.await(1, TimeUnit.SECONDS);
        }
        catch (InterruptedException ex) {
          Thread.currentThread().interrupt();
        }
      }
    }

    @Override
    public void handleFailure(Throwable ex) {
      this.events.add("failure-" + this.closeCount.incrementAndGet());
    }

    @Override
    public void afterConnectionClosed() {
      this.events.add("closed-" + this.closeCount.incrementAndGet());
      this.firstCloseLatch.countDown();
    }
  }

}
