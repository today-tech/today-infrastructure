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

// Modifications Copyright 2017 - 2027 the TODAY authors.

package infra.test.web.mock.client;

import org.junit.jupiter.api.AutoClose;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import java.util.zip.GZIPOutputStream;

import infra.core.ParameterizedTypeReference;
import infra.http.client.ClientHttpRequestFactory;
import infra.http.client.HttpComponentsClientHttpRequestFactory;
import infra.http.client.JdkClientHttpRequestFactory;
import infra.http.client.ReactorClientHttpRequestFactory;
import infra.http.converter.multipart.Part;
import infra.util.MultiValueMap;
import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import okio.Buffer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.argumentSet;

/**
 * Integration tests for {@link RestTestClient} against a live server.
 */
@ParameterizedClass
@MethodSource("clientHttpRequestFactories")
class RestTestClientIntegrationTests {

  static Stream<Arguments> clientHttpRequestFactories() {
    return Stream.of(
            argumentSet("JDK HttpClient", new JdkClientHttpRequestFactory()),
            argumentSet("Reactor Netty", new ReactorClientHttpRequestFactory()),
            argumentSet("HttpComponents", new HttpComponentsClientHttpRequestFactory())
    );
  }

  @AutoClose
  private final MockWebServer server = new MockWebServer();

  private final RestTestClient testClient;

  RestTestClientIntegrationTests(ClientHttpRequestFactory requestFactory) throws IOException {
    this.server.start();
    this.testClient = RestTestClient.bindToServer(requestFactory)
            .baseURI(this.server.url("/").toString())
            .build();
  }

  @Test
  void readsDiskBackedMultipartResponse() throws IOException {
    byte[] fileContent = new byte[256 * 1024 + 1];
    Arrays.fill(fileContent, (byte) 0xff);
    var body = new Buffer()
            .writeUtf8("--test\r\nContent-Disposition: attachment; filename=\"data.bin\"\r\n\r\n")
            .write(fileContent)
            .writeUtf8("\r\n--test\r\n\r\nsecond part\r\n--test--\r\n");
    this.server.enqueue(new MockResponse.Builder()
            .setHeader("Content-Type", "multipart/mixed; boundary=\"test\"")
            .chunkedBody(body, 1024)
            .build());

    var bodyType = new ParameterizedTypeReference<MultiValueMap<String, Part>>() { };
    var parts = this.testClient.get().uri("/").exchangeSuccessfully().expectBody(bodyType).returnResult().getResponseBody();
    assertThat(parts).isNotNull();
    try {
      assertThat(parts).containsOnlyKeys("");
      var attachments = parts.get("");
      assertThat(attachments).hasSize(2);
      Part file = attachments.get(0);
      assertThat(file.isInMemory()).isFalse();
      assertThat(file.getOriginalFilename()).isEqualTo("data.bin");
      try (var input = file.getInputStream()) {
        assertThat(input.readAllBytes()).isEqualTo(fileContent);
      }
      assertThat(attachments.get(1).getContentAsString()).isEqualTo("second part");
    }
    finally {
      for (var values : parts.values()) {
        for (Part part : values) {
          part.cleanup();
        }
      }
    }
  }

  @Test
  void sequentialRequestsNotConsumingBody() {
    for (int i = 0; i < 10; i++) {
      this.server.enqueue(new MockResponse.Builder()
              .setHeader("Content-Type", "text/plain").body("Hello !").build());
      this.testClient.get().uri("/").exchange().expectStatus().isOk();
    }
  }

  @Test
  @Timeout(value = 10, unit = TimeUnit.SECONDS)
  void sequentialRequestsWithCompressedBody() throws IOException {
    String body = "x".repeat(4096);
    ByteArrayOutputStream output = new ByteArrayOutputStream();
    try (GZIPOutputStream gzip = new GZIPOutputStream(output)) {
      gzip.write(body.getBytes(StandardCharsets.UTF_8));
    }
    byte[] compressed = output.toByteArray();
    for (int i = 0; i < 10; i++) {
      this.server.enqueue(new MockResponse.Builder()
              .setHeader("Content-Type", "text/plain")
              .setHeader("Content-Encoding", "gzip")
              .chunkedBody(new Buffer().write(compressed), 1024)
              .build());
      this.testClient.get().uri("/").exchange().expectStatus().isOk();
    }
  }

}
