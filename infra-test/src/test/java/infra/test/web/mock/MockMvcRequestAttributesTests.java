/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

// Modifications Copyright 2017 - 2026 the TODAY authors.

package infra.test.web.mock;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicReference;

import infra.web.HttpExchangeHolder;
import infra.web.ServerHttpExchange;
import infra.web.annotation.GetMapping;
import infra.web.annotation.RestController;
import infra.web.mock.MockServerHttpExchange;

import static infra.test.web.mock.request.MockMvcRequestBuilders.get;
import static infra.test.web.mock.result.MockMvcResultMatchers.status;
import static infra.test.web.mock.setup.MockMvcBuilders.standaloneSetup;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

/**
 * Tests that {@link MockMvc} binds the current {@link ServerHttpExchange} only
 * while performing the request and restores the previous exchange afterward,
 * even if the request fails.
 *
 * @author Raphael Vullriede
 * @since 1.0
 * @see infra.test.web.mock.samples.spr.ServerHttpExchangeHolderTests
 */
class MockMvcRequestAttributesTests {

  private final ServerHttpExchange previousExchange = new MockServerHttpExchange();

  @BeforeEach
  void bindPreviousExchange() {
    HttpExchangeHolder.set(this.previousExchange);
  }

  @AfterEach
  void resetExchange() {
    HttpExchangeHolder.cleanup();
  }

  @Test
  void exchangeIsBoundWhileDefaultResultActionsAreApplied() throws Exception {
    AtomicReference<ServerHttpExchange> boundExchange = new AtomicReference<>();
    MockMvc mockMvc = standaloneSetup(new TestController())
            .alwaysDo(result -> boundExchange.set(HttpExchangeHolder.current()))
            .build();

    MvcResult mvcResult = mockMvc.perform(get("/")).andReturn();

    assertThat(boundExchange.get()).isInstanceOf(MockServerHttpExchange.class).isSameAs(mvcResult.getExchange());
    assertThat(HttpExchangeHolder.current()).isSameAs(this.previousExchange);
  }

  @Test
  void previousExchangeIsRestoredIfFilterFails() {
    MockMvc mockMvc = standaloneSetup(new TestController())
            .addFilters((exchange, chain) -> {
              throw new IllegalStateException("Filter failure");
            })
            .build();

    assertThatIllegalStateException().isThrownBy(() -> mockMvc.perform(get("/")));

    assertThat(HttpExchangeHolder.current()).isSameAs(this.previousExchange);
  }

  @Test
  void previousExchangeIsRestoredIfHandlerFails() throws Exception {
    MockMvc mockMvc = standaloneSetup(new TestController()).build();

    assertHandlerFailure(mockMvc);

    assertThat(HttpExchangeHolder.current()).isSameAs(this.previousExchange);
  }

  @Test
  void previousExchangeIsRestoredIfDefaultResultActionFails() {
    MockMvc mockMvc = standaloneSetup(new TestController())
            .alwaysExpect(status().isNotFound())
            .build();

    assertThatExceptionOfType(AssertionError.class).isThrownBy(() -> mockMvc.perform(get("/")));

    assertThat(HttpExchangeHolder.current()).isSameAs(this.previousExchange);
  }

  @Test
  void exchangeIsResetIfRequestFailsWithoutPreviousExchange() throws Exception {
    HttpExchangeHolder.cleanup();
    MockMvc mockMvc = standaloneSetup(new TestController()).build();

    assertHandlerFailure(mockMvc);

    assertThat(HttpExchangeHolder.current()).isNull();
  }

  private void assertHandlerFailure(MockMvc mockMvc) throws Exception {
    MvcResult result = mockMvc.perform(get("/failure"))
            .andExpect(status().isInternalServerError())
            .andReturn();
    assertThat(result.getUnresolvedException())
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("Handler failure");
  }

  @RestController
  static class TestController {

    @GetMapping("/")
    String handle() {
      return "OK";
    }

    @GetMapping("/failure")
    String fail() {
      throw new IllegalStateException("Handler failure");
    }
  }
}
