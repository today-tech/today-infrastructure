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

// Modifications Copyright 2017 - 2026 the TODAY authors.

package infra.test.web.mock.setup;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Duration;
import java.util.Collections;
import java.util.List;

import infra.context.ApplicationContext;
import infra.stereotype.Controller;
import infra.test.web.mock.MockMvc;
import infra.web.Filter;
import infra.web.annotation.RequestMapping;
import infra.web.handler.method.HandlerMethod;
import infra.web.handler.method.RequestMappingHandlerMapping;
import infra.web.mock.MockRequest;
import infra.web.mock.MockResponse;
import infra.web.mock.MockServerHttpExchange;

import static infra.test.web.mock.request.MockMvcRequestBuilders.get;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

/**
 * Tests for {@link StandaloneMockMvcBuilder}
 *
 * @author Rossen Stoyanchev
 * @author Rob Winch
 * @author Sebastien Deleuze
 */
class StandaloneMockMvcBuilderTests {

  @Test
  void placeHoldersInRequestMapping() throws Exception {
    TestStandaloneMockMvcBuilder builder = new TestStandaloneMockMvcBuilder(new PlaceholderController());
    builder.addPlaceholderValue("sys.login.ajax", "/foo");
    builder.build();

    RequestMappingHandlerMapping hm = builder.wac.getBean(RequestMappingHandlerMapping.class);

    MockRequest request = new MockRequest("GET", "/foo");
    HandlerMethod handler = (HandlerMethod) hm.getHandler(new MockServerHttpExchange(null,
            request, new MockResponse()));

    assertThat(handler).isNotNull();
    assertThat(handler.getMethod().getName()).isEqualTo("handleWithPlaceholders");
  }

  @Test
  void suffixPatternMatch() throws Exception {
    TestStandaloneMockMvcBuilder builder = new TestStandaloneMockMvcBuilder(new PersonController());
    builder.build();

    RequestMappingHandlerMapping hm = builder.wac.getBean(RequestMappingHandlerMapping.class);

    MockRequest request = new MockRequest("GET", "/persons");
    HandlerMethod handler = (HandlerMethod) hm.getHandler(new MockServerHttpExchange(null,
            request, new MockResponse()));
    assertThat(handler).isNotNull();
    assertThat(handler.getMethod().getName()).isEqualTo("persons");

    request = new MockRequest("GET", "/persons.xml");
    assertThat(hm.getHandler(new MockServerHttpExchange(null, request, new MockResponse()))).isNull();
  }

  @Test
  void addFiltersFromListAppliesFiltersInOrderToEveryRequest() throws Exception {
    ConfigurableMockMvcBuilder<?> builder = MockMvcBuilders.standaloneSetup(new PersonController());
    MockMvc mvc = builder.addFilters(List.of(headerFilter("first"), headerFilter("second")))
            .addFilters(headerFilter("third"))
            .build();

    for (String path : List.of("/persons", "/forward")) {
      MockResponse response = mvc.perform(get(path)).andReturn().getResponse();
      assertThat(response.getHeaders("X-Filter")).containsExactly("first", "second", "third");
    }
  }

  @Test
  void addFiltersWithEmptyListPreservesExistingFilters() throws Exception {
    MockMvc mvc = MockMvcBuilders.standaloneSetup(new PersonController())
            .addFilter(headerFilter("existing"))
            .addFilters(List.of())
            .build();

    MockResponse response = mvc.perform(get("/persons")).andReturn().getResponse();
    assertThat(response.getHeaders("X-Filter")).containsExactly("existing");
  }

  @Test
  void addFiltersRejectsNullArrayOrList() {
    StandaloneMockMvcBuilder builder = MockMvcBuilders.standaloneSetup(new PersonController());
    assertThatIllegalArgumentException().isThrownBy(() -> builder.addFilters((Filter[]) null))
            .withMessage("filters is required");
    assertThatIllegalArgumentException().isThrownBy(() -> builder.addFilters((List<Filter>) null))
            .withMessage("filters is required");
  }

  @Test
  void addFiltersRejectsNullElement() {
    StandaloneMockMvcBuilder builder = MockMvcBuilders.standaloneSetup(new PersonController());
    assertThatIllegalArgumentException().isThrownBy(() -> builder.addFilters(Collections.singletonList(null)))
            .withMessage("filters cannot contain null values");
    assertThatIllegalArgumentException().isThrownBy(() -> builder.addFilters((Filter) null))
            .withMessage("filters cannot contain null values");
  }

  @Test
  void defaultConfigurerCanBeAppliedWithoutChangingHandlerRegistration() {
    TestStandaloneMockMvcBuilder builder = new TestStandaloneMockMvcBuilder(new PersonController());
    builder.apply(new MockMvcConfigurer() { }).build();

    assertThat(builder.wac.getBean(RequestMappingHandlerMapping.class).getHandlerMethods().values())
            .anySatisfy(handler -> assertThat(handler.getMethod().getName()).isEqualTo("persons"));
  }

  @ParameterizedTest
  @CsvSource({
          "PT-1S, Timeout must not be negative",
          "PT0.000000001S, Timeout must be zero or at least 1 millisecond",
          "PT9223372036854775807S, Timeout is too large"
  })
  void setAsyncRequestTimeoutRejectsInvalidValues(Duration timeout, String message) {
    StandaloneMockMvcBuilder builder = MockMvcBuilders.standaloneSetup(new PersonController());

    assertThatIllegalArgumentException().isThrownBy(() -> builder.setAsyncRequestTimeout(timeout))
            .withMessage(message);
  }

  private static Filter headerFilter(String name) {
    return (exchange, chain) -> {
      exchange.addHeader("X-Filter", name);
      chain.doFilter(exchange);
    };
  }

  @Controller
  private static class PlaceholderController {

    @RequestMapping(value = "${sys.login.ajax}")
    private void handleWithPlaceholders() { }
  }

  private static class TestStandaloneMockMvcBuilder extends StandaloneMockMvcBuilder {

    private ApplicationContext wac;

    private TestStandaloneMockMvcBuilder(Object... controllers) {
      super(controllers);
    }

    @Override
    protected ApplicationContext initApplicationContext() {
      this.wac = super.initApplicationContext();
      return this.wac;
    }
  }

  @Controller
  private static class PersonController {

    @RequestMapping(value = "/persons")
    public String persons() {
      return null;
    }

    @RequestMapping(value = "/forward")
    public String forward() {
      return "forward:/persons";
    }
  }

}
