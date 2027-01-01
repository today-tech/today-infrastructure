/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

// Modifications Copyright 2017 - 2027 the TODAY authors.

package infra.test.web.mock.client;

import org.jspecify.annotations.Nullable;

import java.time.Duration;

import infra.http.converter.HttpMessageConverter;
import infra.test.web.mock.client.MockMvcWebTestClient.RouterFunctionSpec;
import infra.test.web.mock.setup.MockMvcBuilders;
import infra.test.web.mock.setup.RouterFunctionMockMvcBuilder;
import infra.web.HandlerExceptionHandler;
import infra.web.HandlerInterceptor;
import infra.web.handler.function.RouterFunction;
import infra.web.util.pattern.PathPatternParser;
import infra.web.view.View;
import infra.web.view.ViewResolver;

final class RouterFunctionMockMvcSpec extends AbstractMockMvcServerSpec<RouterFunctionSpec> implements RouterFunctionSpec {

  private final RouterFunctionMockMvcBuilder builder;

  RouterFunctionMockMvcSpec(RouterFunction<?>... routes) {
    this.builder = MockMvcBuilders.routerFunctions(routes);
  }

  @Override
  protected RouterFunctionMockMvcBuilder getMockMvcBuilder() {
    return this.builder;
  }

  @Override
  public RouterFunctionSpec messageConverters(HttpMessageConverter<?>... converters) {
    this.builder.setMessageConverters(converters);
    return this;
  }

  @Override
  public RouterFunctionSpec interceptors(HandlerInterceptor... interceptors) {
    return mappedInterceptors(null, interceptors);
  }

  @Override
  public RouterFunctionSpec mappedInterceptors(@Nullable String[] patterns, HandlerInterceptor... interceptors) {
    this.builder.addMappedInterceptors(patterns, interceptors);
    return this;
  }

  @Override
  public RouterFunctionSpec asyncRequestTimeout(Duration timeout) {
    this.builder.setAsyncRequestTimeout(timeout);
    return this;
  }

  @Override
  public RouterFunctionSpec handlerExceptionHandlers(HandlerExceptionHandler... handlers) {
    this.builder.setHandlerExceptionHandlers(handlers);
    return this;
  }

  @Override
  public RouterFunctionSpec viewResolvers(ViewResolver... resolvers) {
    this.builder.setViewResolvers(resolvers);
    return this;
  }

  @Override
  public RouterFunctionSpec singleView(View view) {
    this.builder.setSingleView(view);
    return this;
  }

  @Override
  public RouterFunctionSpec patternParser(@Nullable PathPatternParser parser) {
    this.builder.setPatternParser(parser);
    return this;
  }

}
