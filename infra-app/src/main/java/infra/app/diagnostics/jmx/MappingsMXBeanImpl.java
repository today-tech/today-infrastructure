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

package infra.app.diagnostics.jmx;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.function.BooleanSupplier;

import infra.context.ConfigurableApplicationContext;
import infra.http.HttpMethod;
import infra.web.handler.method.HandlerMethod;
import infra.web.handler.method.RequestMappingInfo;
import infra.web.handler.method.RequestMappingInfoHandlerMapping;

final class MappingsMXBeanImpl implements MappingsMXBean {

  private final ConfigurableApplicationContext context;

  private final BooleanSupplier available;

  MappingsMXBeanImpl(ConfigurableApplicationContext context, BooleanSupplier available) {
    this.context = context;
    this.available = available;
  }

  @Override
  public @Nullable MappingsDescriptor getMappingsData() {
    if (!this.available.getAsBoolean()) {
      return null;
    }
    var mappings = new ArrayList<MappingDescriptor>();
    @Nullable ConfigurableApplicationContext current = this.context;
    while (current != null) {
      var factory = current.getBeanFactory();
      String contextId = current.getId();
      for (String name : factory.getBeanNamesForType(RequestMappingInfoHandlerMapping.class, false, false)) {
        if (factory.getSingleton(name) instanceof RequestMappingInfoHandlerMapping handlerMapping) {
          handlerMapping.getHandlerMethods().forEach((mapping, handler) -> mappings.add(describe(contextId, name, mapping, handler)));
        }
      }
      current = current.getParent() instanceof ConfigurableApplicationContext parent ? parent : null;
    }
    mappings.sort(Comparator.comparing(MappingDescriptor::contextId).thenComparing(MappingDescriptor::mappingBean)
            .thenComparing(MappingDescriptor::predicate));
    return new MappingsDescriptor(List.copyOf(mappings));
  }

  private static MappingDescriptor describe(String contextId, String beanName, RequestMappingInfo mapping, HandlerMethod handler) {
    var method = handler.getMethod();
    return new MappingDescriptor(contextId, beanName, mapping.toString(), List.copyOf(mapping.getPatternValues()),
            mapping.getMethodsCondition().getMethods().stream().map(HttpMethod::name).toList(),
            mapping.getParamsCondition().getExpressions().stream().map(Object::toString).toList(),
            mapping.getHeadersCondition().getExpressions().stream().map(Object::toString).toList(),
            describeExpressions(mapping.getConsumesCondition().getExpressions()),
            describeExpressions(mapping.getProducesCondition().getExpressions()),
            handler.getBeanType().getName(), method.getName(), Arrays.stream(method.getParameterTypes()).map(Class::getTypeName).toList());
  }

  private static List<String> describeExpressions(Collection<?> expressions) {
    return expressions.stream().map(Object::toString).toList();
  }
}
