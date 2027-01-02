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

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;

import infra.core.ParameterizedTypeReference;
import infra.core.io.ByteArrayResource;
import infra.http.HttpEntity;
import infra.http.HttpHeaders;
import infra.http.HttpMethod;
import infra.http.MediaType;
import infra.http.converter.multipart.MultipartUtils;
import infra.http.converter.multipart.Part;
import infra.test.web.mock.MockMvc;
import infra.test.web.mock.setup.MockMvcBuilders;
import infra.util.LinkedMultiValueMap;
import infra.util.MultiValueMap;
import infra.web.ServerHttpExchange;
import infra.web.annotation.CookieValue;
import infra.web.annotation.GetMapping;
import infra.web.annotation.PostMapping;
import infra.web.annotation.RequestBody;
import infra.web.annotation.RequestPart;
import infra.web.annotation.RequestParam;
import infra.web.annotation.RestController;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests that use a {@link RestTestClient} configured with a {@link MockMvc} instance
 * that uses a standalone controller.
 *
 * @author Rob Worsnop
 * @author Sam Brannen
 * @since 1.0
 */
class MockMvcRestTestClientTests {

  private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new TestController()).build();

  private final RestTestClient client = RestTestClient.bindTo(this.mockMvc).build();

  @Test
  void multipartFieldsAndRepeatedFilesReachController() {
    var parts = new LinkedMultiValueMap<String, Object>();
    parts.add("text", "hello");
    for (String name : List.of("first", "second")) {
      parts.add("files", new ByteArrayResource(name.getBytes(StandardCharsets.UTF_8)) {
        @Override
        public String getName() {
          return name + ".txt";
        }
      });
    }
    this.client.post().uri("/upload").contentType(MediaType.MULTIPART_FORM_DATA).body(parts)
            .exchange().expectStatus().isOk().expectBody(String.class).isEqualTo("hello:first.txt:second");
  }

  @Test
  void requestBodyAndRequestPartShareTheExchangeParts() {
    var parts = new LinkedMultiValueMap<String, Object>();
    parts.add("file", new ByteArrayResource(new byte[] { 1, 2, 3 }));
    this.client.post().uri("/reuse").contentType(MediaType.MULTIPART_FORM_DATA).body(parts)
            .exchangeSuccessfully().expectBody(String.class).isEqualTo("shared");
  }

  @Test
  void readsMultipartResponseAfterTheExchangeCloses() throws IOException {
    var bodyType = new ParameterizedTypeReference<MultiValueMap<String, Part>>() { };
    var parts = this.client.get().uri("/download").exchangeSuccessfully().returnResult(bodyType).getResponseBody();
    assertThat(parts).isNotNull();
    try {
      assertThat(parts.keySet()).containsExactly("text", "file");
      assertThat(parts.get("text")).allMatch(Part::isFormField)
              .extracting(Part::getContentAsString).containsExactly("hello", "你好", "");
      Part file = parts.getFirst("file");
      assertThat(file.getOriginalFilename()).isEqualTo("data.bin");
      assertThat(file.getHeaders().getFirst("X-Part")).isEqualTo("example");
      assertThat(file.getContentType()).isEqualTo(MediaType.APPLICATION_OCTET_STREAM);
      assertThat(file.getContentAsByteArray()).containsExactly(0, 127, -1, 10);
      try (var body = file.getInputStream()) {
        assertThat(body.readAllBytes()).containsExactly(0, 127, -1, 10);
      }
    }
    finally {
      MultipartUtils.cleanupParts(parts);
    }
  }

  @Test
  void requestFactoryParsesCookiesInHeaders() throws IOException {
    var factory = new MockMvcClientHttpRequestFactory(this.mockMvc);
    var request = factory.createRequest(URI.create("/foo"), HttpMethod.GET);
    request.getHeaders().add(HttpHeaders.COOKIE, "other=value; session=abc=123");
    try (var response = request.execute()) {
      assertThat(response.getStatusCode().value()).isEqualTo(200);
      assertThat(response.getHeaders().getFirst(HttpHeaders.SET_COOKIE)).startsWith("session=abc=123");
    }
  }

  @Test
  void jsonPathPreservesNullWithBothClients() {
    var type = new ParameterizedTypeReference<List<String>>() { };
    this.client.get().uri("/json").exchange().expectBody()
            .jsonPath("$.name").value(value -> assertThat(value).isNull())
            .jsonPath("$.name").value(String.class, value -> assertThat(value).isNull())
            .jsonPath("$.name").value(type, value -> assertThat(value).isNull());
    MockMvcWebTestClient.bindTo(this.mockMvc).build().get().uri("/json").exchange().expectBody()
            .jsonPath("$.name").value(value -> assertThat(value).isNull())
            .jsonPath("$.name").value(String.class, value -> assertThat(value).isNull())
            .jsonPath("$.name").value(type, value -> assertThat(value).isNull());
  }

  @Test
  void emptyBodyAndMappedNullReachRestClientConsumers() {
    this.client.get().uri("/error").exchange().expectBody(String.class)
            .value(body -> assertThat(body).isNull())
            .value(body -> body == null ? null : body.length(), length -> assertThat(length).isNull());
  }

  @Test
  void withResult() {
    client.get()
            .uri("/foo")
            .cookie("session", "12345")
            .exchange()
            .expectCookie().valueEquals("session", "12345")
            .expectBody(String.class)
            .isEqualTo("bar");
  }

  @Test
  void withError() {
    client.get()
            .uri("/error")
            .exchange()
            .expectStatus().isBadRequest()
            .expectBody().isEmpty();
  }

  @Test
  void withErrorAndBody() {
    client.get().uri("/errorbody")
            .exchange()
            .expectStatus().isBadRequest()
            .expectBody(String.class)
            .isEqualTo("some really bad request");
  }

  @RestController
  static class TestController {

    @PostMapping("/reuse")
    String reuse(@RequestPart("file") Part file, @RequestBody MultiValueMap<String, Part> parts, ServerHttpExchange exchange) {
      assertThat(parts).isSameAs(exchange.asMultipartRequest().getParts());
      assertThat(parts.getFirst("file")).isSameAs(file);
      return "shared";
    }

    @GetMapping(value = "/download", produces = MediaType.MULTIPART_FORM_DATA_VALUE)
    MultiValueMap<String, Object> download() {
      var parts = new LinkedMultiValueMap<String, Object>();
      parts.add("text", "hello");
      parts.add("text", "你好");
      parts.add("text", "");
      var headers = HttpHeaders.forWritable();
      headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);
      headers.setContentDispositionFormData("file", "data.bin");
      headers.add("X-Part", "example");
      parts.add("file", new HttpEntity<>(new byte[] { 0, 127, -1, 10 }, headers));
      return parts;
    }

    @PostMapping("/upload")
    String upload(@RequestParam("text") String text, @RequestParam("files") List<Part> files) throws IOException {
      assertThat(files).hasSize(2);
      return text + ":" + files.get(0).getOriginalFilename() + ":" + files.get(1).getContentAsString();
    }

    @GetMapping(value = "/json", produces = MediaType.APPLICATION_JSON_VALUE)
    String json() {
      return "{\"name\":null}";
    }

    @GetMapping("/foo")
    void foo(@CookieValue("session") String session, ServerHttpExchange response) throws IOException {
      response.getWriter().write("bar");
      response.addCookie("session", builder -> builder.value(session));
    }

    @GetMapping("/error")
    void handleError(ServerHttpExchange response) throws Exception {
      response.sendError(400);
    }

    @GetMapping("/errorbody")
    void handleErrorWithBody(ServerHttpExchange response) throws Exception {
      response.sendError(400);
      response.getWriter().write("some really bad request");
    }
  }

}
