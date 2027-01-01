/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

// Modifications Copyright 2017 - 2027 the TODAY authors.

package infra.test.web.reactive.server.assertj;

import org.assertj.core.api.AbstractMapAssert;
import org.assertj.core.api.Assertions;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

import infra.http.ResponseCookie;

/**
 * AssertJ assertions for the first response cookie with each name.
 *
 * @since 1.0
 */
public class ResponseCookieMapAssert extends AbstractMapAssert<ResponseCookieMapAssert,
        Map<String, ResponseCookie>, String, ResponseCookie> {

  /**
   * Index the response cookies by name, retaining the first occurrence.
   */
  public ResponseCookieMapAssert(ResponseCookie[] actual) {
    super(toMap(actual), ResponseCookieMapAssert.class);
    as("Cookies");
  }

  private static Map<String, ResponseCookie> toMap(ResponseCookie[] cookies) {
    Map<String, ResponseCookie> result = new LinkedHashMap<>();
    for (ResponseCookie cookie : cookies) {
      result.putIfAbsent(cookie.getName(), cookie);
    }
    return result;
  }

  /**
   * Assert that the given cookie is present.
   */
  public ResponseCookieMapAssert containsCookie(String name) {
    return containsKey(name);
  }

  /**
   * Assert that all the given cookies are present.
   */
  public ResponseCookieMapAssert containsCookies(String... names) {
    return containsKeys(names);
  }

  /**
   * Assert that the given cookie is absent.
   */
  public ResponseCookieMapAssert doesNotContainCookie(String name) {
    return doesNotContainKey(name);
  }

  /**
   * Assert that all the given cookies are absent.
   */
  public ResponseCookieMapAssert doesNotContainCookies(String... names) {
    return doesNotContainKeys(names);
  }

  /**
   * Apply additional assertions to the named cookie.
   */
  public ResponseCookieMapAssert hasCookieSatisfying(String name, Consumer<ResponseCookie> requirements) {
    return hasEntrySatisfying(name, requirements);
  }

  /**
   * Assert the cookie value.
   */
  public ResponseCookieMapAssert hasValue(String name, String expected) {
    return hasCookieSatisfying(name, cookie -> Assertions.assertThat(cookie.getValue()).isEqualTo(expected));
  }

  /**
   * Assert the cookie's maximum age.
   */
  public ResponseCookieMapAssert hasMaxAge(String name, Duration expected) {
    return hasCookieSatisfying(name, cookie -> Assertions.assertThat(cookie.getMaxAge()).isEqualTo(expected));
  }

  /**
   * Assert the cookie path.
   */
  public ResponseCookieMapAssert hasPath(String name, String expected) {
    return hasCookieSatisfying(name, cookie -> Assertions.assertThat(cookie.getPath()).isEqualTo(expected));
  }

  /**
   * Assert the cookie domain.
   */
  public ResponseCookieMapAssert hasDomain(String name, String expected) {
    return hasCookieSatisfying(name, cookie -> Assertions.assertThat(cookie.getDomain()).isEqualTo(expected));
  }

  /**
   * Assert the Secure flag.
   */
  public ResponseCookieMapAssert isSecure(String name, boolean expected) {
    return hasCookieSatisfying(name, cookie -> Assertions.assertThat(cookie.isSecure()).isEqualTo(expected));
  }

  /**
   * Assert the HttpOnly flag.
   */
  public ResponseCookieMapAssert isHttpOnly(String name, boolean expected) {
    return hasCookieSatisfying(name, cookie -> Assertions.assertThat(cookie.isHttpOnly()).isEqualTo(expected));
  }

}
