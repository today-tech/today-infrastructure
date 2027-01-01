/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

// Modifications Copyright 2017 - 2027 the TODAY authors.

package infra.test.web.mock.setup;

import org.junit.jupiter.api.Test;

import infra.session.Session;
import infra.test.web.mock.MockMvc;
import infra.web.ServerHttpExchange;
import infra.web.annotation.GetMapping;
import infra.web.annotation.RestController;

import static infra.test.web.mock.request.MockMvcRequestBuilders.get;
import static infra.test.web.mock.result.MockMvcResultMatchers.content;
import static infra.test.web.mock.result.MockMvcResultMatchers.status;
import static infra.test.web.mock.setup.SharedHttpSessionConfigurer.sharedHttpSession;
import static org.assertj.core.api.Assertions.assertThat;

class SharedHttpSessionTests {

  private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new TestController()).apply(sharedHttpSession()).build();

  @Test
  void sharesTheSessionUntilInvalidated() throws Exception {
    var first = this.mvc.perform(get("/session")).andExpect(content().string("1")).andReturn();
    Session session = first.getRequest().getSession(false);
    assertThat(session).isNotNull();
    var second = this.mvc.perform(get("/session")).andExpect(content().string("2")).andReturn();
    assertThat(second.getRequest().getSession(false)).isSameAs(session);
    this.mvc.perform(get("/invalidate")).andExpect(status().isOk());
    this.mvc.perform(get("/session")).andExpect(content().string("1"));
  }

  @Test
  void doesNotEagerlyCreateOrShareAcrossClients() throws Exception {
    var result = this.mvc.perform(get("/no-session")).andExpect(status().isOk()).andReturn();
    assertThat(result.getRequest().getSession(false)).isNull();
    assertThat(result.getExchange().getSession(false)).isNull();
    this.mvc.perform(get("/session")).andExpect(content().string("1"));
    var other = MockMvcBuilders.standaloneSetup(new TestController()).apply(sharedHttpSession()).build();
    other.perform(get("/session")).andExpect(content().string("1"));
    this.mvc.perform(get("/session")).andExpect(content().string("2"));
  }

  @RestController
  static class TestController {

    @GetMapping("/session")
    String handle(Session session) {
      Integer count = (Integer) session.getAttribute("counter");
      int next = (count == null ? 1 : count + 1);
      session.setAttribute("counter", next);
      return Integer.toString(next);
    }

    @GetMapping("/invalidate")
    void invalidate(ServerHttpExchange exchange) {
      exchange.getSession().invalidate();
    }

    @GetMapping("/no-session")
    String noSession() {
      return "ok";
    }
  }

}
