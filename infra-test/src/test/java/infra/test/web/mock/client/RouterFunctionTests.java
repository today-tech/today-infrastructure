/*
 * Copyright 2017 - 2027 the TODAY authors.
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

package infra.test.web.mock.client;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import infra.http.client.version.ApiVersionInserter;
import infra.test.web.mock.setup.MockMvcBuilders;
import infra.web.ServerHttpExchange;
import infra.web.accept.DefaultApiVersionStrategy;
import infra.web.accept.SemanticApiVersionParser;
import infra.web.annotation.GetMapping;
import infra.web.annotation.RestController;
import infra.web.handler.function.RouterFunction;
import infra.web.handler.function.RouterFunctions;
import infra.web.handler.function.ServerResponse;
import infra.web.handler.function.support.RouterFunctionMapping;
import infra.web.util.pattern.PathPatternParser;

import static infra.test.web.mock.request.MockMvcRequestBuilders.get;
import static infra.test.web.mock.result.MockMvcResultMatchers.content;
import static infra.test.web.mock.result.MockMvcResultMatchers.status;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class RouterFunctionTests {

  private final AtomicInteger hits = new AtomicInteger();

  private final RouterFunction<ServerResponse> route = RouterFunctions.route().GET("/fn", request -> {
    this.hits.incrementAndGet();
    return ServerResponse.ok().body("local");
  }).build();

  @Test
  void routesAreDispatchedInOrderAndUnmatchedRequestsReturn404() throws Exception {
    var fallback = RouterFunctions.route().GET("/fn", request -> ServerResponse.ok().body("wrong"))
            .GET("/other", request -> ServerResponse.ok().body("other")).build();
    var mvc = MockMvcBuilders.routerFunctions(this.route, fallback).build();
    mvc.perform(get("/fn")).andExpect(status().isOk()).andExpect(content().string("local"));
    mvc.perform(get("/other")).andExpect(content().string("other"));
    mvc.perform(get("/missing")).andExpect(status().isNotFound());
    assertThat(this.hits).hasValue(1);
    assertThatIllegalArgumentException().isThrownBy(MockMvcBuilders::routerFunctions);
    assertThatIllegalArgumentException().isThrownBy(() -> MockMvcBuilders.routerFunctions(this.route, null));
  }

  @Test
  void customRouterMappingHandlesRequestsWithConfiguredParser() throws Exception {
    var lookups = new AtomicInteger();
    var mapping = new RouterFunctionMapping() {
      @Override
      protected Object getHandlerInternal(ServerHttpExchange exchange) throws Exception {
        lookups.incrementAndGet();
        return super.getHandlerInternal(exchange);
      }
    };
    PathPatternParser parser = new PathPatternParser();
    parser.setCaseSensitive(false);
    var mvc = MockMvcBuilders.routerFunctions(this.route)
            .setCustomHandlerMapping(() -> mapping).setPatternParser(parser).build();

    assertThat(mvc.getMockContext().getApplicationContext().getBean(RouterFunctionMapping.class)).isSameAs(mapping);
    assertThat(mapping.getPatternParser()).isSameAs(parser);
    mvc.perform(get("/FN")).andExpect(status().isOk()).andExpect(content().string("local"));
    assertThat(lookups).hasValue(1);
    assertThat(this.hits).hasValue(1);
  }

  @Test
  void rejectsMissingRouterMappingFactory() {
    assertThatIllegalArgumentException().isThrownBy(() -> MockMvcBuilders.routerFunctions(this.route)
            .setCustomHandlerMapping(null)).withMessage("factory is required");
  }

  @Test
  void bothClientsDispatchAbsoluteUrisInProcess() {
    PathPatternParser parser = new PathPatternParser();
    parser.setCaseSensitive(false);
    var web = MockMvcWebTestClient.bindToRouterFunction(this.route).patternParser(parser).build();
    web.get().uri("http://127.0.0.1:1/FN").exchangeSuccessfully().expectBody(String.class).isEqualTo("local");
    web.get().uri("/missing").exchange().expectStatus().isNotFound();
    var rest = RestTestClient.bindToRouterFunction(this.route).configureServer(builder -> builder.setPatternParser(parser)).build();
    rest.get().uri("http://127.0.0.1:1/FN").exchangeSuccessfully().expectBody(String.class).isEqualTo("local");
    rest.get().uri("/missing").exchange().expectStatus().isNotFound();
    assertThat(this.hits).hasValue(2);
  }

  @Test
  void controllerSpecAppliesVersionStrategyAndPatternParser() {
    PathPatternParser parser = new PathPatternParser();
    parser.setCaseSensitive(false);
    var strategy = new DefaultApiVersionStrategy(List.of(request -> request.getHeader("Version")),
            new SemanticApiVersionParser(), true, null, true, null, null);
    var client = MockMvcWebTestClient.bindToController(new VersionedController())
            .apiVersionStrategy(strategy).patternParser(parser).configureClient()
            .apiVersionInserter(ApiVersionInserter.forHeader("Version")).defaultApiVersion("1.1").build();
    client.get().uri("/HELLO").exchangeSuccessfully().expectBody(String.class).isEqualTo("hello");
  }

  @RestController
  static class VersionedController {

    @GetMapping(path = "/hello", version = "1.1")
    String hello() {
      return "hello";
    }
  }

}
