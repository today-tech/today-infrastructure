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

package infra.web.filter;

import org.jspecify.annotations.Nullable;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import infra.http.HttpHeaders;
import infra.http.HttpStatus;
import infra.http.server.PathContainer;
import infra.http.server.RequestPath;
import infra.util.Assert;
import infra.web.DelegatingServerHttpExchange;
import infra.web.Filter;
import infra.web.FilterChain;
import infra.web.ServerHttpExchange;
import infra.web.util.pattern.PathPattern;
import infra.web.util.pattern.PathPatternParser;

/**
 * Remove trailing slashes from matching request paths before handler mapping.
 * <p>Configure the filter to redirect to the new path or to pass a wrapped
 * exchange to the rest of the filter chain. The application's root path is
 * excluded. Register this filter before other filters that rely on the path,
 * and after any filter that establishes the external request URL.
 *
 * @author Rossen Stoyanchev
 * @since 1.0
 */
public final class UrlHandlerFilter implements Filter {

  private final List<TrailingSlashHandler> handlers;

  private UrlHandlerFilter(List<TrailingSlashHandler> handlers) {
    this.handlers = List.copyOf(handlers);
  }

  @Override
  public void doFilter(ServerHttpExchange exchange, FilterChain chain) throws Exception {
    RequestPath requestPath = exchange.getRequestPath();
    PathContainer path = requestPath.pathWithinApplication();
    if (path.value().length() > 1 && path.value().endsWith("/")) {
      for (TrailingSlashHandler handler : this.handlers) {
        for (PathPattern pattern : handler.patterns) {
          if (pattern.matches(path)) {
            handler.handle(exchange, requestPath, chain);
            return;
          }
        }
      }
    }
    chain.doFilter(exchange);
  }

  /**
   * Configure handling of trailing slashes for the given application-relative patterns.
   *
   * @param pathPatterns paths to handle, for example {@code "/api/**"} or {@code "/api/users"}
   * @return a spec for configuring how matching requests are handled
   */
  public static Builder.TrailingSlashSpec trailingSlashHandler(String... pathPatterns) {
    return new DefaultBuilder().trailingSlashHandler(pathPatterns);
  }

  private static String trimTrailingSlash(String value) {
    return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
  }

  /**
   * Builder for {@link UrlHandlerFilter}.
   */
  public interface Builder {

    /**
     * Add a handler for requests matching the given paths and ending in a slash.
     *
     * @param pathPatterns the application-relative path patterns to match
     * @return a spec for configuring the handler
     */
    TrailingSlashSpec trailingSlashHandler(String... pathPatterns);

    /**
     * Return a filter with the configured handlers in registration order.
     */
    UrlHandlerFilter build();

    /**
     * Configuration for one trailing slash handler.
     */
    interface TrailingSlashSpec {

      /**
       * Invoke a consumer on the original exchange before handling the trailing slash.
       *
       * @param consumer the consumer to invoke
       * @return this spec
       */
      TrailingSlashSpec intercept(Consumer<ServerHttpExchange> consumer);

      /**
       * Redirect to the same path with the trailing slash removed.
       *
       * @param status the redirect status to use
       * @return the builder for adding more handlers or building the filter
       */
      Builder redirect(HttpStatus status);

      /**
       * Pass a wrapped exchange with the trailing slash removed to the rest of the filter chain.
       *
       * @return the builder for adding more handlers or building the filter
       */
      Builder wrapRequest();
    }
  }

  private static final class DefaultBuilder implements Builder {

    private final ArrayList<TrailingSlashHandler> handlers = new ArrayList<>();

    @Override
    public TrailingSlashSpec trailingSlashHandler(String... pathPatterns) {
      ArrayList<PathPattern> patterns = new ArrayList<>(pathPatterns.length);
      for (String pattern : pathPatterns) {
        String trailingSlashPattern = pattern.endsWith("**") || pattern.endsWith("/") ? pattern : pattern + '/';
        patterns.add(PathPatternParser.defaultInstance.parse(trailingSlashPattern));
      }
      return new DefaultTrailingSlashSpec(patterns);
    }

    @Override
    public UrlHandlerFilter build() {
      return new UrlHandlerFilter(this.handlers);
    }

    private final class DefaultTrailingSlashSpec implements TrailingSlashSpec {

      private final List<PathPattern> patterns;

      private @Nullable Consumer<ServerHttpExchange> interceptor;

      DefaultTrailingSlashSpec(List<PathPattern> patterns) {
        this.patterns = patterns;
      }

      @Override
      public TrailingSlashSpec intercept(Consumer<ServerHttpExchange> consumer) {
        Assert.notNull(consumer, "Consumer is required");
        this.interceptor = this.interceptor != null ? this.interceptor.andThen(consumer) : consumer;
        return this;
      }

      @Override
      public Builder redirect(HttpStatus status) {
        Assert.notNull(status, "Redirect status is required");
        Assert.isTrue(status.is3xxRedirection(), "Status must be a redirection status");
        return addHandler(status);
      }

      @Override
      public Builder wrapRequest() {
        return addHandler(null);
      }

      private Builder addHandler(@Nullable HttpStatus status) {
        handlers.add(new TrailingSlashHandler(this.patterns, this.interceptor, status));
        return DefaultBuilder.this;
      }
    }
  }

  private record TrailingSlashHandler(List<PathPattern> patterns,
          @Nullable Consumer<ServerHttpExchange> interceptor, @Nullable HttpStatus redirectStatus) {

    void handle(ServerHttpExchange exchange, RequestPath requestPath, FilterChain chain) throws Exception {
      if (this.interceptor != null) {
        this.interceptor.accept(exchange);
      }
      String path = trimTrailingSlash(requestPath.value());
      if (this.redirectStatus == null) {
        chain.doFilter(new TrailingSlashExchange(exchange, path, requestPath.contextPath().value()));
      }
      else {
        // Keep the Location an absolute path on the current origin.
        int start = 0;
        while (start + 1 < path.length() && path.charAt(start) == '/' && path.charAt(start + 1) == '/') {
          start++;
        }
        String location = path.substring(start);
        String query = exchange.getQueryString();
        if (query != null) {
          location += '?' + query;
        }
        URI target = URI.create(location);
        Assert.state(location.startsWith("/") && target.getRawAuthority() == null && target.getRawFragment() == null,
                "Expected a redirect path on the current origin");
        exchange.setStatus(this.redirectStatus);
        exchange.setHeader(HttpHeaders.LOCATION, location);
        exchange.flush();
      }
    }
  }

  private static final class TrailingSlashExchange extends DelegatingServerHttpExchange {

    private final RequestPath requestPath;

    TrailingSlashExchange(ServerHttpExchange exchange, String path, String contextPath) {
      super(exchange);
      this.requestPath = RequestPath.parse(path, contextPath);
    }

    @Override
    public String getRequestURI() {
      return isForward() ? super.getRequestURI() : this.requestPath.value();
    }

    @Override
    public RequestPath getRequestPath() {
      return isForward() ? super.getRequestPath() : this.requestPath;
    }

    @Override
    public String getRequestURL() {
      String url = super.getRequestURL();
      return isForward() ? url : trimTrailingSlash(url);
    }

    @Override
    public URI getURI() {
      URI uri = super.getURI();
      if (isForward()) {
        return uri;
      }
      String query = uri.getRawQuery();
      return URI.create(query == null ? getRequestURL() : getRequestURL() + '?' + query);
    }

    private boolean isForward() {
      return Boolean.TRUE.equals(getAttribute(FORWARD_ATTRIBUTE));
    }
  }

}
