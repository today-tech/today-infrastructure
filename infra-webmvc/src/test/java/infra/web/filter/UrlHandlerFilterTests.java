/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

// Modifications Copyright 2017 - 2026 the TODAY authors.

package infra.web.filter;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.concurrent.atomic.AtomicBoolean;

import infra.http.HttpHeaders;
import infra.http.HttpStatus;
import infra.http.server.RequestPath;
import infra.web.ServerHttpExchange;
import infra.web.mock.MockFilterChain;
import infra.web.mock.MockRequest;
import infra.web.mock.MockResponse;
import infra.web.mock.MockServerHttpExchange;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

/**
 * Tests for {@link UrlHandlerFilter}.
 *
 * @author Rossen Stoyanchev
 */
class UrlHandlerFilterTests {

  @ParameterizedTest
  @CsvSource({ "/path/**, /path/a%2Fb", "/path/*, /path/a%2Fb", "/path/123, /path/123", "/path/123/, /path/123" })
  void wrapsMatchingRequest(String pattern, String path) throws Exception {
    MockRequest request = new MockRequest("POST", path + '/');
    request.setQueryString("foo=%20");
    MockServerHttpExchange exchange = new MockServerHttpExchange(request);
    RequestPath originalPath = exchange.getRequestPath();
    MockFilterChain chain = new MockFilterChain();

    UrlHandlerFilter.trailingSlashHandler(pattern).wrapRequest().build().doFilter(exchange, chain);

    ServerHttpExchange actual = chain.getContext();
    assertThat(actual).isNotNull().isNotSameAs(exchange);
    assertThat(actual.getRequestURI()).isEqualTo(path);
    assertThat(actual.getRequestPath().value()).isEqualTo(path);
    assertThat(actual.getRequestURL()).isEqualTo("http://localhost" + path);
    assertThat(actual.getURI().toString()).isEqualTo("http://localhost" + path + "?foo=%20");
    assertThat(actual.getQueryString()).isEqualTo("foo=%20");
    assertThat(actual.getMethodAsString()).isEqualTo("POST");
    assertThat(exchange.getRequestPath()).isSameAs(originalPath);
    assertThat(exchange.getRequestURI()).isEqualTo(path + '/');
  }

  @ParameterizedTest
  @ValueSource(strings = { "/path/123/", "//path/123/", "///path/123/", "////path/123/" })
  void redirectsToSameOriginAndPreservesQuery(String path) throws Exception {
    MockRequest request = new MockRequest("GET", path);
    request.setQueryString("foo=%20");
    MockResponse response = new MockResponse();
    MockServerHttpExchange exchange = new MockServerHttpExchange(request, response);
    AtomicBoolean headersWritten = new AtomicBoolean();
    exchange.registerCallback(ServerHttpExchange.Lifecycle.COMMITTED, "headersWritten", () -> headersWritten.set(true));
    MockFilterChain chain = new MockFilterChain();

    UrlHandlerFilter.trailingSlashHandler("/**").redirect(HttpStatus.PERMANENT_REDIRECT)
            .build().doFilter(exchange, chain);

    assertThat(chain.getContext()).isNull();
    assertThat(response.getStatus()).isEqualTo(308);
    assertThat(response.getHeader(HttpHeaders.LOCATION)).isEqualTo("/path/123?foo=%20");
    assertThat(headersWritten).isTrue();
  }

  @ParameterizedTest
  @CsvSource({ "/path/**, /path/123", "/path/*, /path/123", "/path/**, /other/", "/**, /" })
  void leavesOtherPathsUnchanged(String pattern, String path) throws Exception {
    MockServerHttpExchange exchange = new MockServerHttpExchange(new MockRequest("GET", path));
    assertUnchanged(pattern, exchange);
  }

  @Test
  void matchesApplicationRelativePathAndPreservesContextPath() throws Exception {
    MockServerHttpExchange exchange = exchangeWithContextPath("/app/path/123/");
    MockFilterChain chain = new MockFilterChain();

    UrlHandlerFilter.trailingSlashHandler("/path/**").wrapRequest().build().doFilter(exchange, chain);

    ServerHttpExchange actual = chain.getContext();
    assertThat(actual).isNotNull();
    assertThat(actual.getRequestURI()).isEqualTo("/app/path/123");
    assertThat(actual.getRequestPath().contextPath().value()).isEqualTo("/app");
    assertThat(actual.getRequestPath().pathWithinApplication().value()).isEqualTo("/path/123");
    assertUnchanged("/**", exchangeWithContextPath("/app/"));
  }

  @Test
  void delegatesPathAccessToOriginalExchangeDuringForward() throws Exception {
    MockServerHttpExchange exchange = new MockServerHttpExchange(new MockRequest("GET", "/path/123/"));
    MockFilterChain chain = new MockFilterChain();
    UrlHandlerFilter.trailingSlashHandler("/path/*").wrapRequest().build().doFilter(exchange, chain);

    ServerHttpExchange actual = chain.getContext();
    assertThat(actual).isNotNull();
    assertThat(actual.getRequestURI()).isEqualTo("/path/123");

    exchange.setAttribute(ServerHttpExchange.FORWARD_ATTRIBUTE, Boolean.TRUE);
    assertThat(actual.getRequestURI()).isEqualTo(exchange.getRequestURI());
    assertThat(actual.getRequestPath()).isSameAs(exchange.getRequestPath());
    assertThat(actual.getURI()).isEqualTo(exchange.getURI());
  }

  @Test
  void firstMatchingHandlerWinsAndRunsItsInterceptorsInOrder() throws Exception {
    MockServerHttpExchange exchange = new MockServerHttpExchange(new MockRequest("GET", "/api/users/"));
    StringBuilder intercepted = new StringBuilder();
    UrlHandlerFilter filter = UrlHandlerFilter.trailingSlashHandler("/api/users")
            .intercept(request -> intercepted.append(request.getRequestURI()))
            .intercept(request -> intercepted.append(" handled"))
            .wrapRequest()
            .trailingSlashHandler("/api/**").redirect(HttpStatus.PERMANENT_REDIRECT).build();
    MockFilterChain chain = new MockFilterChain();

    filter.doFilter(exchange, chain);

    assertThat(intercepted.toString()).isEqualTo("/api/users/ handled");
    assertThat(chain.getContext()).isNotNull();
    assertThat(chain.getContext().getRequestURI()).isEqualTo("/api/users");
  }

  @Test
  void rejectsNonRedirectStatus() {
    assertThatIllegalArgumentException().isThrownBy(() -> UrlHandlerFilter.trailingSlashHandler("/**")
            .redirect(HttpStatus.OK));
  }

  private static void assertUnchanged(String pattern, MockServerHttpExchange exchange) throws Exception {
    MockFilterChain chain = new MockFilterChain();
    UrlHandlerFilter.trailingSlashHandler(pattern).wrapRequest().build().doFilter(exchange, chain);
    assertThat(chain.getContext()).isSameAs(exchange);

    chain.reset();
    UrlHandlerFilter.trailingSlashHandler(pattern).redirect(HttpStatus.PERMANENT_REDIRECT)
            .build().doFilter(exchange, chain);
    assertThat(chain.getContext()).isSameAs(exchange);
    assertThat(exchange.isCommitted()).isFalse();
  }

  private static MockServerHttpExchange exchangeWithContextPath(String path) {
    return new MockServerHttpExchange(new MockRequest("GET", path)) {
      @Override
      protected RequestPath readRequestPath() {
        return RequestPath.parse(getRequestURI(), "/app");
      }
    };
  }

}
