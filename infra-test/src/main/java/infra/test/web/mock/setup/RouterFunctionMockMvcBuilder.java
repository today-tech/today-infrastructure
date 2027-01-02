/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

// Modifications Copyright 2017 - 2027 the TODAY authors.

package infra.test.web.mock.setup;

import org.jspecify.annotations.Nullable;

import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;

import infra.context.ApplicationContext;
import infra.http.converter.HttpMessageConverter;
import infra.util.Assert;
import infra.web.HandlerExceptionHandler;
import infra.web.HandlerInterceptor;
import infra.web.handler.function.RouterFunction;
import infra.web.handler.function.support.RouterFunctionMapping;
import infra.web.util.pattern.PathPatternParser;
import infra.web.view.View;
import infra.web.view.ViewResolver;

/**
 * Standalone MockMvc setup for MVC router functions. Uses the same converters,
 * interceptors and return value handlers as the standalone controller setup.
 *
 * @see MockMvcBuilders#routerFunctions(RouterFunction...)
 * @since 1.0
 */
public final class RouterFunctionMockMvcBuilder extends AbstractMockMvcBuilder<RouterFunctionMockMvcBuilder> {

  private final StandaloneMockMvcBuilder setup;

  RouterFunctionMockMvcBuilder(RouterFunction<?>... routes) {
    Assert.notEmpty(routes, "At least one router function is required");
    Assert.noNullElements(routes, "Router functions must not contain null elements");
    RouterFunction<?> route = routes[0];
    for (int i = 1; i < routes.length; i++) {
      route = route.andOther(routes[i]);
    }
    this.setup = new StandaloneMockMvcBuilder(route);
  }

  /**
   * Configure message conversion for request and response bodies.
   */
  public RouterFunctionMockMvcBuilder setMessageConverters(HttpMessageConverter<?>... converters) {
    this.setup.setMessageConverters(converters);
    return this;
  }

  /**
   * Add interceptors for all paths.
   */
  public RouterFunctionMockMvcBuilder addInterceptors(HandlerInterceptor... interceptors) {
    return addMappedInterceptors(null, interceptors);
  }

  /**
   * Add interceptors for the supplied path patterns.
   */
  public RouterFunctionMockMvcBuilder addMappedInterceptors(@Nullable String[] patterns, HandlerInterceptor... interceptors) {
    this.setup.addMappedInterceptors(patterns, interceptors);
    return this;
  }

  /**
   * Configure the exception handlers for the supplied routes.
   */
  public RouterFunctionMockMvcBuilder setHandlerExceptionHandlers(HandlerExceptionHandler... handlers) {
    this.setup.setHandlerExceptionHandlers(handlers);
    return this;
  }

  /**
   * Configure the exception handlers for the supplied routes.
   */
  public RouterFunctionMockMvcBuilder setHandlerExceptionHandlers(List<HandlerExceptionHandler> handlers) {
    this.setup.setHandlerExceptionHandlers(handlers);
    return this;
  }

  /**
   * Supply a custom {@link RouterFunctionMapping} for this standalone setup.
   * The mapping receives the same MVC configuration as the default mapping.
   *
   * @param factory the factory to invoke when building MockMvc
   */
  public RouterFunctionMockMvcBuilder setCustomHandlerMapping(Supplier<RouterFunctionMapping> factory) {
    Assert.notNull(factory, "factory is required");
    this.setup.setRouterFunctionMappingFactory(factory);
    return this;
  }

  /**
   * Configure view resolution for rendering responses.
   */
  public RouterFunctionMockMvcBuilder setViewResolvers(ViewResolver... resolvers) {
    this.setup.setViewResolvers(resolvers);
    return this;
  }

  /**
   * Resolve every view name to the supplied view.
   */
  public RouterFunctionMockMvcBuilder setSingleView(View view) {
    this.setup.setSingleView(view);
    return this;
  }

  /**
   * Set the timeout for asynchronous requests.
   */
  public RouterFunctionMockMvcBuilder setAsyncRequestTimeout(@Nullable Duration timeout) {
    this.setup.setAsyncRequestTimeout(timeout);
    return this;
  }

  /**
   * Set the path pattern parser for the supplied router functions.
   */
  public RouterFunctionMockMvcBuilder setPatternParser(@Nullable PathPatternParser parser) {
    this.setup.setPatternParser(parser);
    return this;
  }

  @Override
  protected ApplicationContext initApplicationContext() {
    return this.setup.initApplicationContext();
  }

}
