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

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Objects;

import infra.app.diagnostics.jmx.MappingsMXBean.MappingDescriptor;
import infra.app.diagnostics.jmx.MappingsMXBean.MappingsDescriptor;
import infra.beans.factory.config.BeanDefinition;
import infra.context.ConfigurableApplicationContext;
import infra.context.support.GenericApplicationContext;
import infra.http.HttpMethod;
import infra.web.handler.method.RequestMappingHandlerMapping;
import infra.web.handler.method.RequestMappingInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class MappingsMXBeanImplTests {

  @Test
  void returnsNullWithoutAccessingTheContextWhenUnavailable() {
    var context = mock(ConfigurableApplicationContext.class);

    assertThat(new MappingsMXBeanImpl(context, () -> false).getMappings()).isNull();
    verifyNoInteractions(context);
  }

  @Test
  void describesRequestConditionsAndHandlerSignature() throws Exception {
    try (var context = new GenericApplicationContext()) {
      context.setId("app");
      context.registerBean("handlerMapping", RequestMappingHandlerMapping.class, RequestMappingHandlerMapping::new);
      context.refresh();
      var route = RequestMappingInfo.paths("/items/{id}")
              .methods(HttpMethod.POST)
              .params("version=1")
              .headers("X-Mode!=quiet")
              .consumes("application/json")
              .produces("text/plain")
              .build();
      registerMapping(context, "handlerMapping", route);

      var expected = new MappingDescriptor("app", "handlerMapping", route.toString(), List.of("/items/{id}"),
              List.of("POST"), List.of("version=1"), List.of("X-Mode!=quiet"), List.of("application/json"),
              List.of("text/plain"), SampleHandler.class.getName(), "handle", List.of("long", "java.lang.String[]"));
      assertThat(new MappingsMXBeanImpl(context, () -> true).getMappings())
              .isEqualTo(new MappingsDescriptor(List.of(expected)));
    }
  }

  @Test
  void sortsMappingsByContextThenBeanNameThenPredicate() throws Exception {
    try (var parent = new GenericApplicationContext(); var child = new GenericApplicationContext(parent)) {
      parent.setId("parent");
      child.setId("child");
      parent.registerBean("sharedMapping", RequestMappingHandlerMapping.class, RequestMappingHandlerMapping::new);
      child.registerBean("sharedMapping", RequestMappingHandlerMapping.class, RequestMappingHandlerMapping::new);
      child.registerBean("firstMapping", RequestMappingHandlerMapping.class, RequestMappingHandlerMapping::new);
      parent.refresh();
      child.refresh();

      var first = RequestMappingInfo.paths("/a").build();
      var last = RequestMappingInfo.paths("/z").build();
      registerMapping(parent, "sharedMapping", first);
      registerMapping(child, "sharedMapping", last);
      registerMapping(child, "sharedMapping", first);
      registerMapping(child, "firstMapping", last);

      var snapshot = Objects.requireNonNull(new MappingsMXBeanImpl(child, () -> true).getMappings());
      assertThat(snapshot.mappings())
              .extracting(MappingDescriptor::contextId, MappingDescriptor::mappingBean, MappingDescriptor::predicate)
              .containsExactly(
                      tuple("child", "firstMapping", last.toString()),
                      tuple("child", "sharedMapping", first.toString()),
                      tuple("child", "sharedMapping", last.toString()),
                      tuple("parent", "sharedMapping", first.toString()));
    }
  }

  @Test
  void returnsAnEmptySnapshotWithoutCreatingLazyOrPrototypeMappings() {
    try (var context = new GenericApplicationContext()) {
      context.registerBean("lazyMapping", RequestMappingHandlerMapping.class, () -> {
        throw new AssertionError("Lazy mapping must not be instantiated");
      }, definition -> definition.setLazyInit(true));
      context.registerBean("prototypeMapping", RequestMappingHandlerMapping.class, () -> {
        throw new AssertionError("Prototype mapping must not be instantiated");
      }, definition -> definition.setScope(BeanDefinition.SCOPE_PROTOTYPE));
      context.refresh();

      assertThat(new MappingsMXBeanImpl(context, () -> true).getMappings())
              .isEqualTo(new MappingsDescriptor(List.of()));
    }
  }

  private static void registerMapping(GenericApplicationContext context, String name, RequestMappingInfo mapping)
          throws NoSuchMethodException {
    context.getBean(name, RequestMappingHandlerMapping.class).registerMapping(mapping, new SampleHandler(),
            SampleHandler.class.getMethod("handle", long.class, String[].class));
  }

  static class SampleHandler {

    public String handle(long id, String[] tags) {
      return "ok";
    }
  }
}
