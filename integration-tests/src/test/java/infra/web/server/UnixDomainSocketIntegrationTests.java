/*
 * Copyright 2017 - 2026 the TODAY authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package infra.web.server;

import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.Channels;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import infra.app.Application;
import infra.context.ConfigurableApplicationContext;
import infra.context.annotation.Configuration;
import infra.context.annotation.config.ImportAutoConfiguration;
import infra.context.config.PropertyPlaceholderAutoConfiguration;
import infra.http.converter.config.HttpMessageConvertersAutoConfiguration;
import infra.scheduling.config.TaskExecutionAutoConfiguration;
import infra.stereotype.Component;
import infra.web.ServerHttpExchange;
import infra.web.annotation.GET;
import infra.web.annotation.RestController;
import infra.web.server.context.WebServerApplicationContext;
import infra.web.server.netty.NettyWebServerFactory;
import infra.web.server.netty.RandomPortWebServerConfig;
import io.netty.channel.MultiThreadIoEventLoopGroup;
import io.netty.channel.nio.NioIoHandler;
import io.netty.channel.socket.nio.NioServerDomainSocketChannel;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration tests for HTTP requests over Unix domain sockets.
 */
@EnabledOnOs({ OS.LINUX, OS.MAC })
class UnixDomainSocketIntegrationTests {

  @ParameterizedTest
  @ValueSource(booleans = { true, false })
  @Timeout(30)
  void servesHttpOverUnixDomainSocket(boolean bindClient) throws Exception {
    // Keep the address short enough for the Unix socket path limit on macOS.
    Path directory = Files.createTempDirectory(Path.of("/tmp"), "infra-uds-");
    Path serverPath = directory.resolve("server.sock");
    Path clientPath = directory.resolve("client.sock");
    try (var context = Application.run(TestConfiguration.class, "--test.socket-path=" + serverPath)) {
      assertThat(((WebServerApplicationContext) context).getWebServer().getPort()).isEqualTo(-1);
      assertThat(serverPath).exists();

      try (SocketChannel client = SocketChannel.open(StandardProtocolFamily.UNIX)) {
        if (bindClient) {
          client.bind(UnixDomainSocketAddress.of(clientPath));
        }
        client.connect(UnixDomainSocketAddress.of(serverPath));
        Channels.newOutputStream(client).write(("GET /addresses HTTP/1.1\r\n"
                + "Host: example.test:8081\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        String response = new String(Channels.newInputStream(client).readAllBytes(), StandardCharsets.UTF_8);

        assertThat(response).startsWith("HTTP/1.1 200 OK\r\n");
        assertThat(response.substring(response.indexOf("\r\n\r\n") + 4).split("\n"))
                .containsExactly(serverPath.toString(), bindClient ? clientPath.toString() : "",
                        "127.0.0.1", "-1", "example.test", "8081", "http://example.test:8081/addresses");
      }
    }
    finally {
      Files.deleteIfExists(clientPath);
      Files.deleteIfExists(serverPath);
      Files.delete(directory);
    }
  }

  @Configuration(proxyBeanMethods = false)
  @ImportAutoConfiguration({ RandomPortWebServerConfig.class, TaskExecutionAutoConfiguration.class,
          HttpMessageConvertersAutoConfiguration.class, PropertyPlaceholderAutoConfiguration.class })
  static class TestConfiguration {

    @Component
    static WebServerFactoryCustomizer<NettyWebServerFactory> unixSocketCustomizer(ConfigurableApplicationContext context) {
      return factory -> {
        factory.setBindAddress(UnixDomainSocketAddress.of(context.getEnvironment().getRequiredProperty("test.socket-path")));
        factory.setSocketChannel(NioServerDomainSocketChannel.class);
        factory.setAcceptorGroup(new MultiThreadIoEventLoopGroup(1, NioIoHandler.newFactory()));
        factory.setWorkerGroup(new MultiThreadIoEventLoopGroup(1, NioIoHandler.newFactory()));
      };
    }

    @Component
    static AddressController addressController() {
      return new AddressController();
    }

  }

  @RestController
  static class AddressController {

    @GET("/addresses")
    String addresses(ServerHttpExchange exchange) {
      return String.join("\n",
              ((UnixDomainSocketAddress) exchange.getLocalAddress()).getPath().toString(),
              ((UnixDomainSocketAddress) exchange.getRemoteAddress()).getPath().toString(),
              exchange.getRemoteIp(), Integer.toString(exchange.getRemotePort()),
              exchange.getServerName(), Integer.toString(exchange.getServerPort()), exchange.getRequestURL());
    }

  }

}
