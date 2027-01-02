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

// Modifications Copyright 2017 - 2027 the TODAY authors.

package infra.web.handler.method.support;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import infra.core.MethodParameter;
import infra.http.HttpHeaders;
import infra.http.HttpInputMessage;
import infra.http.MediaType;
import infra.http.converter.HttpMessageConverter;
import infra.http.converter.SmartHttpMessageConverter;
import infra.http.converter.multipart.MultipartHttpMessageConverter;
import infra.http.converter.multipart.MultipartInputMessage;
import infra.http.converter.multipart.MultipartUtils;
import infra.http.converter.multipart.Part;
import infra.util.CollectionUtils;
import infra.util.MultiValueMap;
import infra.web.ServerHttpExchange;
import infra.web.handler.method.ControllerAdviceBean;
import infra.web.handler.method.RequestBodyAdvice;
import infra.web.handler.method.ResponseBodyAdvice;
import infra.web.handler.method.support.AbstractMessageConverterMethodArgumentResolver.EmptyBodyCheckingHttpInputMessage;

/**
 * Invokes {@link RequestBodyAdvice} and {@link ResponseBodyAdvice} where each
 * instance may be (and is most likely) wrapped with
 * {@link ControllerAdviceBean ControllerAdviceBean}.
 *
 * @author Rossen Stoyanchev
 * @author <a href="https://github.com/TAKETODAY">Harry Yang</a>
 * @since 1.0
 */
public class RequestResponseBodyAdviceChain implements RequestBodyAdvice, ResponseBodyAdvice<Object> {

  private final ArrayList<Object> requestBodyAdvice = new ArrayList<>(4);

  private final ArrayList<Object> responseBodyAdvice = new ArrayList<>(4);

  /**
   * Create an instance from a list of objects that are either of type
   * {@code ControllerAdviceBean} or {@code RequestBodyAdvice}.
   */
  public RequestResponseBodyAdviceChain(@Nullable List<Object> requestResponseBodyAdvice) {
    this.requestBodyAdvice.addAll(getAdviceByType(requestResponseBodyAdvice, RequestBodyAdvice.class));
    this.responseBodyAdvice.addAll(getAdviceByType(requestResponseBodyAdvice, ResponseBodyAdvice.class));
  }

  @SuppressWarnings("unchecked")
  public static <T> List<T> getAdviceByType(@Nullable List<Object> bodyAdvice, Class<T> adviceType) {
    if (bodyAdvice != null) {
      ArrayList<T> result = new ArrayList<>();
      for (Object advice : bodyAdvice) {
        Class<?> beanType = advice instanceof ControllerAdviceBean adviceBean
                ? adviceBean.getBeanType() : advice.getClass();
        if (beanType != null && adviceType.isAssignableFrom(beanType)) {
          result.add((T) advice);
        }
      }
      return result;
    }
    return Collections.emptyList();
  }

  @Override
  public boolean supports(MethodParameter parameter, Type type, HttpMessageConverter<?> converter) {
    throw new UnsupportedOperationException("Not implemented");
  }

  @Override
  public boolean supports(@Nullable Object body, @Nullable MethodParameter returnType, HttpMessageConverter<?> converter) {
    throw new UnsupportedOperationException("Not implemented");
  }

  @Override
  public HttpInputMessage beforeBodyRead(HttpInputMessage inputMessage, MethodParameter parameter,
          Type targetType, HttpMessageConverter<?> converter) throws IOException {

    if (inputMessage instanceof EmptyBodyCheckingHttpInputMessage checked) {
      inputMessage = checked.messageToRead();
    }
    HttpInputMessage original = inputMessage;
    for (RequestBodyAdvice advice : getMatchingAdvice(parameter, RequestBodyAdvice.class, requestBodyAdvice)) {
      if (advice.supports(parameter, targetType, converter)) {
        inputMessage = advice.beforeBodyRead(inputMessage, parameter, targetType, converter);
      }
    }
    if (converter instanceof MultipartHttpMessageConverter
            && original instanceof ServerHttpExchange exchange
            && !(inputMessage instanceof MultipartInputMessage)) {
      return new ReplacedMultipartBody(exchange, inputMessage);
    }
    return inputMessage;
  }

  @Override
  public @Nullable Map<String, Object> determineReadHints(MethodParameter parameter, Type targetType, SmartHttpMessageConverter<?> selected) {
    Map<String, Object> hints = null;
    for (RequestBodyAdvice advice : getMatchingAdvice(parameter, RequestBodyAdvice.class, requestBodyAdvice)) {
      if (advice.supports(parameter, targetType, selected)) {
        Map<String, Object> adviceHints = advice.determineReadHints(parameter, targetType, selected);
        if (adviceHints != null) {
          if (hints == null) {
            hints = new HashMap<>(adviceHints.size());
          }
          hints.putAll(adviceHints);
        }
      }
    }
    return hints;
  }

  @Override
  public Object afterBodyRead(Object body, HttpInputMessage inputMessage,
          MethodParameter parameter, Type targetType, HttpMessageConverter<?> converter) {

    if (inputMessage instanceof ReplacedMultipartBody replacement) {
      // Register cleanup before advice can replace the result or throw an exception.
      @SuppressWarnings("unchecked")
      var parts = (MultiValueMap<String, Part>) body;
      replacement.exchange().registerCompletedCallback(() -> MultipartUtils.cleanupParts(parts));
      inputMessage = replacement.message();
    }
    for (RequestBodyAdvice advice : getMatchingAdvice(parameter, RequestBodyAdvice.class, requestBodyAdvice)) {
      if (advice.supports(parameter, targetType, converter)) {
        body = advice.afterBodyRead(body, inputMessage, parameter, targetType, converter);
      }
    }
    return body;
  }

  @Override
  @Nullable
  @SuppressWarnings({ "unchecked", "rawtypes" })
  public Object beforeBodyWrite(@Nullable Object body, @Nullable MethodParameter returnType,
          MediaType contentType, HttpMessageConverter<?> selected, ServerHttpExchange context) {

    for (ResponseBodyAdvice advice : getMatchingAdvice(returnType, ResponseBodyAdvice.class, responseBodyAdvice)) {
      if (advice.supports(body, returnType, selected)) {
        body = advice.beforeBodyWrite(body, returnType, contentType, selected, context);
      }
    }
    return body;
  }

  @Override
  @SuppressWarnings({ "unchecked", "rawtypes" })
  public @Nullable Map<String, Object> determineWriteHints(@Nullable Object body, @Nullable MethodParameter returnType,
          MediaType selectedContentType, SmartHttpMessageConverter<?> selected) {
    Map<String, Object> hints = null;
    for (ResponseBodyAdvice advice : getMatchingAdvice(returnType, ResponseBodyAdvice.class, responseBodyAdvice)) {
      if (advice.supports(body, returnType, selected)) {
        Map<String, Object> adviceHints = advice.determineWriteHints(body, returnType, selectedContentType, selected);
        if (adviceHints != null) {
          if (hints == null) {
            hints = new HashMap<>(adviceHints.size());
          }
          hints.putAll(adviceHints);
        }
      }
    }
    return hints;
  }

  @Override
  @Nullable
  public Object handleEmptyBody(@Nullable Object body, HttpInputMessage inputMessage,
          MethodParameter parameter, Type targetType, HttpMessageConverter<?> converter) {

    for (RequestBodyAdvice advice : getMatchingAdvice(parameter, RequestBodyAdvice.class, requestBodyAdvice)) {
      if (advice.supports(parameter, targetType, converter)) {
        body = advice.handleEmptyBody(body, inputMessage, parameter, targetType, converter);
      }
    }
    return body;
  }

  @SuppressWarnings({ "unchecked", "rawtypes" })
  private <A> List<A> getMatchingAdvice(@Nullable MethodParameter parameter,
          Class<? extends A> adviceType, List<Object> availableAdvice) {
    if (CollectionUtils.isEmpty(availableAdvice)) {
      return Collections.emptyList();
    }

    Class<?> containingClass = null;
    ArrayList result = new ArrayList<>(availableAdvice.size());
    for (Object advice : availableAdvice) {
      if (advice instanceof ControllerAdviceBean adviceBean) {
        if (containingClass == null && parameter != null) {
          containingClass = parameter.getContainingClass();
        }

        if (!adviceBean.isApplicableToBeanType(containingClass)) {
          continue;
        }
        advice = adviceBean.resolveBean();
      }
      if (adviceType.isInstance(advice)) {
        result.add(advice);
      }
    }
    return result;
  }

  private record ReplacedMultipartBody(ServerHttpExchange exchange, HttpInputMessage message) implements HttpInputMessage {

    @Override
    public HttpHeaders getHeaders() {
      return message.getHeaders();
    }

    @Override
    public @Nullable MediaType getContentType() {
      return message.getContentType();
    }

    @Override
    public long getContentLength() {
      return message.getContentLength();
    }

    @Override
    public InputStream getBody() throws IOException {
      return message.getBody();
    }
  }

}
