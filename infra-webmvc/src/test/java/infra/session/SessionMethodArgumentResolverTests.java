/*
 * Copyright 2017 - 2026 the TODAY authors.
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

package infra.session;

import org.junit.jupiter.api.Test;

import infra.web.handler.method.HandlerParameter;
import infra.web.mock.MockServerHttpExchange;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * @author <a href="https://github.com/TAKETODAY">海子 Yang</a>
 * @since 1.0
 */
class SessionMethodArgumentResolverTests {

  @Test
  void supportsParameterWithWebSessionTypeReturnsTrue() {
    SessionMethodArgumentResolver resolver = new SessionMethodArgumentResolver();

    HandlerParameter parameter = mock(HandlerParameter.class);
    when(parameter.isAssignableTo(Session.class)).thenReturn(true);

    boolean result = resolver.supportsParameter(parameter);

    assertThat(result).isTrue();
  }

  @Test
  void supportsParameterWithNonWebSessionTypeReturnsFalse() {
    SessionMethodArgumentResolver resolver = new SessionMethodArgumentResolver();

    HandlerParameter parameter = mock(HandlerParameter.class);
    when(parameter.isAssignableTo(Session.class)).thenReturn(false);

    boolean result = resolver.supportsParameter(parameter);

    assertThat(result).isFalse();
  }

  @Test
  void resolveArgumentWithRequiredParameterReturnsSession() {
    SessionMethodArgumentResolver resolver = new SessionMethodArgumentResolver();

    MockServerHttpExchange context = new MockServerHttpExchange();
    HandlerParameter parameter = mock(HandlerParameter.class);

    when(parameter.isRequired()).thenReturn(true);

    Object result = resolver.resolveArgument(context, parameter);

    assertThat(result).isNotNull().isSameAs(context.getSession(false));
  }

  @Test
  void resolveArgumentWithOptionalParameterReturnsSessionIfExists() {
    SessionMethodArgumentResolver resolver = new SessionMethodArgumentResolver();

    MockServerHttpExchange context = new MockServerHttpExchange();
    Session session = context.getSession();
    HandlerParameter parameter = mock(HandlerParameter.class);

    when(parameter.isRequired()).thenReturn(false);

    Object result = resolver.resolveArgument(context, parameter);

    assertThat(result).isSameAs(session);
  }

  @Test
  void resolveArgumentWithOptionalParameterReturnsNullWhenNoSession() {
    SessionMethodArgumentResolver resolver = new SessionMethodArgumentResolver();

    MockServerHttpExchange context = new MockServerHttpExchange();
    HandlerParameter parameter = mock(HandlerParameter.class);

    when(parameter.isRequired()).thenReturn(false);

    Object result = resolver.resolveArgument(context, parameter);

    assertThat(result).isNull();
    assertThat(context.getSession(false)).isNull();
  }

}
