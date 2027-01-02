/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

// Modifications Copyright 2017 - 2027 the TODAY authors.

package infra.test.web.reactive.server.assertj;

import org.assertj.core.api.AbstractByteArrayAssert;
import org.assertj.core.api.AbstractObjectAssert;
import org.assertj.core.api.AbstractStringAssert;
import org.assertj.core.api.Assertions;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Collection;

import infra.http.HttpStatus;
import infra.http.MediaType;
import infra.http.ResponseCookie;
import infra.test.http.HttpHeadersAssert;
import infra.test.http.MediaTypeAssert;
import infra.test.json.AbstractJsonContentAssert;
import infra.test.json.JsonContent;
import infra.test.web.reactive.server.ExchangeResult;

/**
 * AssertJ assertions on the status, headers, cookies and body of a WebTestClient response.
 *
 * @author Rossen Stoyanchev
 * @since 1.0
 */
public class WebTestClientResponseAssert extends AbstractObjectAssert<WebTestClientResponseAssert, WebTestClientResponse> {

  private final ExchangeResult result;

  WebTestClientResponseAssert(WebTestClientResponse actual) {
    super(actual, WebTestClientResponseAssert.class);
    this.result = actual.getExchangeResult();
  }

  /**
   * Assert the numeric response status.
   */
  public WebTestClientResponseAssert hasStatus(int expected) {
    Assertions.assertThat(this.result.getStatus().value()).as("HTTP status code").isEqualTo(expected);
    return this.myself;
  }

  /**
   * Assert the response status.
   */
  public WebTestClientResponseAssert hasStatus(HttpStatus expected) {
    return hasStatus(expected.value());
  }

  /**
   * Assert a 200 response.
   */
  public WebTestClientResponseAssert hasStatusOk() {
    return hasStatus(HttpStatus.OK);
  }

  /**
   * Assert an informational response.
   */
  public WebTestClientResponseAssert hasStatus1xxInformational() {
    return hasStatusSeries(HttpStatus.Series.INFORMATIONAL);
  }

  /**
   * Assert a successful response.
   */
  public WebTestClientResponseAssert hasStatus2xxSuccessful() {
    return hasStatusSeries(HttpStatus.Series.SUCCESSFUL);
  }

  /**
   * Assert a redirection response.
   */
  public WebTestClientResponseAssert hasStatus3xxRedirection() {
    return hasStatusSeries(HttpStatus.Series.REDIRECTION);
  }

  /**
   * Assert a client error response.
   */
  public WebTestClientResponseAssert hasStatus4xxClientError() {
    return hasStatusSeries(HttpStatus.Series.CLIENT_ERROR);
  }

  /**
   * Assert a server error response.
   */
  public WebTestClientResponseAssert hasStatus5xxServerError() {
    return hasStatusSeries(HttpStatus.Series.SERVER_ERROR);
  }

  private WebTestClientResponseAssert hasStatusSeries(HttpStatus.Series expected) {
    Assertions.assertThat(HttpStatus.Series.resolve(this.result.getStatus().value()))
            .as("HTTP status series").isEqualTo(expected);
    return this.myself;
  }

  /**
   * Access assertions on the response headers.
   */
  public HttpHeadersAssert headers() {
    return new HttpHeadersAssert(this.result.getResponseHeaders());
  }

  /**
   * Assert that the response contains the named header.
   */
  public WebTestClientResponseAssert containsHeader(String name) {
    headers().containsHeader(name);
    return this.myself;
  }

  /**
   * Assert that the response omits the named header.
   */
  public WebTestClientResponseAssert doesNotContainHeader(String name) {
    headers().doesNotContainHeader(name);
    return this.myself;
  }

  /**
   * Assert the value of a response header.
   */
  public WebTestClientResponseAssert hasHeader(String name, String value) {
    headers().hasValue(name, value);
    return this.myself;
  }

  /**
   * Access assertions on the response content type.
   */
  public MediaTypeAssert contentType() {
    return new MediaTypeAssert(this.result.getResponseHeaders().getContentType());
  }

  /**
   * Assert the exact response content type.
   */
  public WebTestClientResponseAssert hasContentType(MediaType expected) {
    contentType().isEqualTo(expected);
    return this.myself;
  }

  /**
   * Assert the exact response content type, including parameters.
   */
  public WebTestClientResponseAssert hasContentType(String expected) {
    contentType().isEqualTo(expected);
    return this.myself;
  }

  /**
   * Assert that the content type is compatible with the given media type.
   */
  public WebTestClientResponseAssert hasContentTypeCompatibleWith(MediaType expected) {
    contentType().isCompatibleWith(expected);
    return this.myself;
  }

  /**
   * Assert compatibility with the given media type string.
   */
  public WebTestClientResponseAssert hasContentTypeCompatibleWith(String expected) {
    contentType().isCompatibleWith(expected);
    return this.myself;
  }

  /**
   * Access assertions on the response cookies.
   */
  public ResponseCookieMapAssert cookies() {
    return new ResponseCookieMapAssert(this.result.getResponseCookies().values().stream()
            .flatMap(Collection::stream).toArray(ResponseCookie[]::new));
  }

  /**
   * Access assertions on the raw response bytes.
   */
  public AbstractByteArrayAssert<?> body() {
    return Assertions.assertThat(this.result.getResponseBodyContent());
  }

  /**
   * Decode the body using the declared charset, defaulting to UTF-8.
   */
  public AbstractStringAssert<?> bodyText() {
    return Assertions.assertThat(readBody());
  }

  /**
   * Assert the decoded response text.
   */
  public WebTestClientResponseAssert hasBodyTextEqualTo(String expected) {
    bodyText().isEqualTo(expected);
    return this.myself;
  }

  /**
   * Access JSON assertions, using the client's codecs for type conversion.
   */
  public AbstractJsonContentAssert<?> bodyJson() {
    return new JsonContent(readBody(), this.result.getJsonConverterDelegate()).assertThat();
  }

  private String readBody() {
    byte[] bytes = this.result.getResponseBodyContent();
    MediaType type = this.result.getResponseHeaders().getContentType();
    Charset charset = (type != null ? type.getCharset() : null);
    return bytes == null ? "" : new String(bytes, charset != null ? charset : StandardCharsets.UTF_8);
  }

}
