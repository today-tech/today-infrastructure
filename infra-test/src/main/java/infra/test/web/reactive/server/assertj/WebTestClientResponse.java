/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

// Modifications Copyright 2017 - 2027 the TODAY authors.

package infra.test.web.reactive.server.assertj;

import org.assertj.core.api.AssertProvider;

import infra.test.web.reactive.server.ExchangeResult;
import infra.test.web.reactive.server.WebTestClient;
import infra.util.Assert;

/**
 * Adapt a WebTestClient exchange for AssertJ assertions.
 * <pre>{@code
 * WebTestClientResponse response = WebTestClientResponse.from(client.get().uri("/hello").exchange());
 * assertThat(response).hasStatusOk().bodyJson().extractingPath("$.name").asString().isEqualTo("Ada");
 * }</pre>
 *
 * @author Rossen Stoyanchev
 * @since 1.0
 */
public interface WebTestClientResponse extends AssertProvider<WebTestClientResponseAssert> {

  /**
   * Return the exchange backing this response.
   */
  ExchangeResult getExchangeResult();

  /**
   * Create a response from the given response specification.
   */
  static WebTestClientResponse from(WebTestClient.ResponseSpec spec) {
    Assert.notNull(spec, "spec is required");
    return from(spec.returnResult());
  }

  /**
   * Create a response from an existing exchange result.
   */
  static WebTestClientResponse from(ExchangeResult result) {
    Assert.notNull(result, "result is required");
    return () -> result;
  }

  @Override
  default WebTestClientResponseAssert assertThat() {
    return new WebTestClientResponseAssert(this);
  }

}
