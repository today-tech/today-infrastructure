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

package infra.web.config.annotation;

import org.jspecify.annotations.Nullable;

import java.util.function.Supplier;

import infra.context.ApplicationContext;
import infra.http.HttpStatusCode;
import infra.util.Assert;
import infra.web.HttpRequestHandler;
import infra.web.RequestToViewNameTranslator;
import infra.web.handler.mvc.ParameterizableViewController;
import infra.web.view.DefaultRequestToViewNameTranslator;
import infra.web.view.View;

/**
 * Fluent configuration for a view controller mapped to a URL path or pattern.
 * Configure the view or return value and, optionally, the response status and
 * content type.
 *
 * @author Rossen Stoyanchev
 * @author Keith Donald
 * @author <a href="https://github.com/TAKETODAY">Harry Yang</a>
 * @see ViewControllerRegistry#addViewController(String)
 * @since 1.0
 */
public class ViewControllerRegistration {

  private final String urlPath;

  private final ParameterizableViewController controller = new ParameterizableViewController();

  /**
   * Create a registration for the given URL path or pattern.
   *
   * @param urlPath the URL path or pattern to map
   * @throws IllegalArgumentException if {@code urlPath} is {@code null}
   */
  public ViewControllerRegistration(String urlPath) {
    Assert.notNull(urlPath, "'urlPath' is required.");
    this.urlPath = urlPath;
  }

  /**
   * Set the HTTP response status code to use.
   * <p>If no status is configured, the controller leaves the response status unchanged.
   * A 3xx status is exposed to the view, and a configured view name is treated as
   * a redirect. A 204 (No Content) status without a view name completes the request
   * without rendering a view.
   *
   * @param statusCode the HTTP status code to use
   * @return this registration for further configuration
   */
  public ViewControllerRegistration setStatusCode(HttpStatusCode statusCode) {
    this.controller.setStatusCode(statusCode);
    return this;
  }

  /**
   * Set the view name to resolve, replacing any previously configured return value.
   * <p>If neither a view name nor a return value is configured and a view is needed,
   * the configured {@link RequestToViewNameTranslator} derives the view name from the
   * request. For example, the default translator maps {@code /foo/bar} to {@code foo/bar}.
   *
   * @param viewName the view name to resolve, or {@code null} to clear the configured value
   * @return this registration for further configuration
   * @see DefaultRequestToViewNameTranslator
   */
  public ViewControllerRegistration setViewName(@Nullable String viewName) {
    this.controller.setViewName(viewName);
    return this;
  }

  /**
   * Set the response {@code Content-Type} before the view is rendered or the return
   * value is produced.
   *
   * @param contentType the media type to set, for example {@code text/html}
   * @return this registration for further configuration
   */
  public ViewControllerRegistration setContentType(String contentType) {
    this.controller.setContentType(contentType);
    return this;
  }

  /**
   * Set the controller's return value, replacing any previously configured view name
   * or return value.
   * <p>A {@link String} is treated as a view name, and a {@link View} is used directly.
   * To compute a result for each request, supply a {@link Supplier} or an
   * {@link HttpRequestHandler}.
   *
   * @param returnValue the value to use as the controller result
   * @return this registration for further configuration
   */
  public ViewControllerRegistration setReturnValue(Object returnValue) {
    this.controller.setReturnValue(returnValue);
    return this;
  }

  /**
   * Set a supplier that is invoked at request time to produce the controller result,
   * replacing any previously configured view name or return value.
   *
   * @param objectSupplier the supplier of the controller result
   * @return this registration for further configuration
   */
  public ViewControllerRegistration setReturnValue(Supplier<Object> objectSupplier) {
    this.controller.setReturnValue(objectSupplier);
    return this;
  }

  /**
   * Delegate request handling to the given handler and use its return value as the
   * controller result, replacing any previously configured view name or return value.
   *
   * @param handler the handler to invoke with the current request
   * @return this registration for further configuration
   */
  public ViewControllerRegistration setReturnValue(HttpRequestHandler handler) {
    this.controller.setReturnValue(handler);
    return this;
  }

  /**
   * Set the application context on the underlying view controller.
   *
   * @param applicationContext the context to use, or {@code null} to clear it
   */
  protected void setApplicationContext(@Nullable ApplicationContext applicationContext) {
    this.controller.setApplicationContext(applicationContext);
  }

  /**
   * Return the URL path or pattern for this registration.
   *
   * @return the registered URL path or pattern
   */
  protected String getUrlPath() {
    return this.urlPath;
  }

  /**
   * Return the underlying controller configured by this registration.
   *
   * @return the view controller for the registered URL path or pattern
   */
  protected ParameterizableViewController getViewController() {
    return this.controller;
  }

}

