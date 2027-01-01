/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

// Modifications Copyright 2017 - 2027 the TODAY authors.

package infra.test.web.reactive.server.assertj;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

import infra.http.HttpStatus;
import infra.http.MediaType;
import infra.http.ResponseCookie;
import infra.test.web.reactive.server.HttpHandlerConnector;
import infra.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class WebTestClientResponseTests {

  private final WebTestClient client = WebTestClient.bindToServer(new HttpHandlerConnector((request, response) -> {
    response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
    response.getHeaders().add("X-Test", "yes");
    response.addCookie(ResponseCookie.builder("id", "abc").path("/").domain("example.org")
            .maxAge(Duration.ofMinutes(1)).secure(true).httpOnly(true).partitioned(true).build());
    return response.writeWith(Mono.just(response.bufferFactory().wrap("{\"name\":\"Ada\"}".getBytes(StandardCharsets.UTF_8))));
  })).build();

  @Test
  void statusHeadersAndCookies() {
    var response = WebTestClientResponse.from(this.client.get().uri("/hello").exchange());
    assertThat(response).hasStatusOk().hasStatus(HttpStatus.OK).hasStatus2xxSuccessful()
            .containsHeader("X-Test").hasHeader("X-Test", "yes").doesNotContainHeader("X-Missing")
            .hasContentType(MediaType.APPLICATION_JSON).hasContentTypeCompatibleWith("application/json");
    assertThat(response).cookies().containsCookie("id").doesNotContainCookie("other")
            .hasValue("id", "abc").hasMaxAge("id", Duration.ofSeconds(60)).hasPath("id", "/")
            .hasDomain("id", "example.org").isSecure("id", true).isHttpOnly("id", true)
            .hasCookieSatisfying("id", cookie -> assertThat(cookie.isPartitioned()).isTrue());
    assertThatExceptionOfType(AssertionError.class).isThrownBy(() -> assertThat(response).hasStatus4xxClientError());
    assertThatExceptionOfType(AssertionError.class).isThrownBy(() -> assertThat(response).cookies().containsCookie("unknown"));
  }

  @Test
  void bodyCanBeReadRepeatedlyAndConvertedAfterDecoding() {
    var result = this.client.get().uri("/hello").exchange().expectBody(String.class).returnResult();
    var response = WebTestClientResponse.from(result);
    assertThat(response.getExchangeResult()).isSameAs(result);
    assertThat(response).body().isEqualTo("{\"name\":\"Ada\"}".getBytes(StandardCharsets.UTF_8));
    assertThat(response).hasBodyTextEqualTo("{\"name\":\"Ada\"}");
    assertThat(response).bodyJson().extractingPath("$.name").asString().isEqualTo("Ada");
    assertThat(response).bodyJson().convertTo(Person.class).isEqualTo(new Person("Ada"));
  }

  @Test
  void unconsumedBodyAndNestedConversion() {
    var json = this.client.post().uri("/hello").exchange();
    assertThat(WebTestClientResponse.from(json)).bodyJson().extractingPath("$")
            .convertTo(Person.class).isEqualTo(new Person("Ada"));
  }

  @Test
  void bodyTextUsesResponseCharset() {
    var client = WebTestClient.bindToServer(new HttpHandlerConnector((request, response) -> {
      response.getHeaders().setContentType(new MediaType("text", "plain", StandardCharsets.UTF_16BE));
      return response.writeWith(Mono.just(response.bufferFactory().wrap("中文".getBytes(StandardCharsets.UTF_16BE))));
    })).build();
    assertThat(WebTestClientResponse.from(client.get().exchange())).hasBodyTextEqualTo("中文");
  }

  record Person(String name) { }

}
