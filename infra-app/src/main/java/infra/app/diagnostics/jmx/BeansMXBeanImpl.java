/*
 * Copyright 2012-present the original author or authors.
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

package infra.app.diagnostics.jmx;

import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

import infra.beans.BeansException;
import infra.beans.factory.annotation.AnnotatedBeanDefinition;
import infra.beans.factory.config.BeanDefinition;
import infra.beans.factory.config.ConfigurableBeanFactory;
import infra.context.ConfigurableApplicationContext;
import infra.util.StringUtils;

final class BeansMXBeanImpl implements BeansMXBean {

  private final ConfigurableApplicationContext context;

  private final BooleanSupplier available;

  BeansMXBeanImpl(ConfigurableApplicationContext context, BooleanSupplier available) {
    this.context = context;
    this.available = available;
  }

  @Override
  public @Nullable BeansDescriptor getBeansSnapshotData() {
    if (!this.available.getAsBoolean()) {
      return null;
    }
    var contexts = new LinkedHashMap<String, ContextBeansDescriptor>();
    for (var current = this.context; current != null; current = configurableParent(current)) {
      var parent = configurableParent(current);
      contexts.put(current.getId(), new ContextBeansDescriptor(describeBeans(current.getBeanFactory()),
              parent == null ? null : parent.getId()));
    }
    return new BeansDescriptor(contexts);
  }

  private static @Nullable ConfigurableApplicationContext configurableParent(ConfigurableApplicationContext context) {
    return context.getParent() instanceof ConfigurableApplicationContext parent ? parent : null;
  }

  private static Map<String, BeanDescriptor> describeBeans(ConfigurableBeanFactory factory) {
    var beans = new LinkedHashMap<String, BeanDescriptor>();
    for (String name : factory.getBeanDefinitionNames()) {
      try {
        var definition = factory.getBeanDefinition(name);
        var merged = factory.getMergedBeanDefinition(name);
        if (definition.getRole() != BeanDefinition.ROLE_INFRASTRUCTURE && !merged.isAbstract()
                && (!merged.isLazyInit() || factory.containsSingleton(name))) {
          beans.put(name, describeBean(factory, name, definition, merged));
        }
      }
      catch (BeansException | LinkageError ignored) {
        // A definition may be removed or its metadata may no longer be resolvable.
      }
    }
    return beans;
  }

  private static BeanDescriptor describeBean(ConfigurableBeanFactory factory, String name,
          BeanDefinition definition, BeanDefinition merged) {
    String scope = StringUtils.hasText(merged.getScope()) ? merged.getScope() : BeanDefinition.SCOPE_SINGLETON;
    return new BeanDescriptor(List.of(factory.getAliases(name)), scope, beanType(factory, name),
            resource(definition, merged), List.of(factory.getDependenciesForBean(name)));
  }

  private static @Nullable String beanType(ConfigurableBeanFactory factory, String name) {
    try {
      Class<?> type = factory.getType(name, false);
      return type == null ? null : type.getName();
    }
    catch (BeansException | LinkageError ignored) {
      return null;
    }
  }

  private static @Nullable String resource(BeanDefinition original, BeanDefinition merged) {
    if (original instanceof AnnotatedBeanDefinition annotated) {
      var factoryMethod = annotated.getFactoryMethodMetadata();
      if (factoryMethod != null) {
        return factoryMethod.getDeclaringClassName();
      }
    }
    return merged.getResourceDescription();
  }
}
