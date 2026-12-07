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

package infra.context.annotation.config;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import infra.beans.factory.annotation.DisableAllDependencyInjection;
import infra.beans.factory.annotation.DisableDependencyInjection;
import infra.beans.factory.annotation.EnableDependencyInjection;
import infra.context.annotation.AnnotationBeanNameGenerator;
import infra.context.annotation.Conditional;
import infra.context.annotation.Configuration;
import infra.context.condition.ConditionalOnClass;
import infra.context.condition.ConditionalOnMissingBean;
import infra.core.annotation.AliasFor;
import infra.stereotype.Component;
import infra.util.InfraStrategies;

/**
 * Marks an auto-configuration class that disables dependency injection after
 * instantiation. It combines {@link DisableDependencyInjection} for the configuration
 * bean itself with {@link DisableAllDependencyInjection} to extend that default to
 * beans created by its {@link Component @Component} factory methods and to nested
 * configuration classes and their factory methods.
 *
 * <p>On a component factory method, this annotation disables dependency injection
 * into the returned bean. Constructor and factory method arguments are still resolved
 * as usual. Use {@link EnableDependencyInjection @EnableDependencyInjection} on a
 * configuration class or a factory method to re-enable injection for the corresponding bean.
 *
 * <p>As with {@link AutoConfiguration @AutoConfiguration},
 * {@link Configuration#proxyBeanMethods() proxyBeanMethods} is set to {@code false}.
 * {@link EnableAutoConfiguration @EnableAutoConfiguration} discovers candidates listed
 * in {@code META-INF/config/infra.context.annotation.config.AutoConfiguration.imports}
 * via {@link ImportCandidates} or registered under {@link EnableAutoConfiguration}
 * via {@link InfraStrategies}.
 *
 * <p>Auto-configuration classes typically use {@link Conditional @Conditional} annotations
 * such as {@link ConditionalOnClass @ConditionalOnClass} and
 * {@link ConditionalOnMissingBean @ConditionalOnMissingBean}.
 * The ordering attributes affect the order in which bean definitions are registered,
 * not the order in which beans are created.
 *
 * @author <a href="https://github.com/TAKETODAY">Harry Yang</a>
 * @since 1.0
 * @see AutoConfiguration
 * @see DisableDependencyInjection
 * @see DisableAllDependencyInjection
 */
@Configuration(proxyBeanMethods = false)
@AutoConfigureBefore
@AutoConfigureAfter
@DisableDependencyInjection
@DisableAllDependencyInjection
@Retention(RetentionPolicy.RUNTIME)
@Target({ ElementType.TYPE, ElementType.METHOD })
public @interface DisableDIAutoConfiguration {

  /**
   * Suggests a bean name for the configuration class itself. If no name is specified,
   * the applicable bean name generator supplies one.
   *
   * <p>Alias for {@link Configuration#value()}.
   *
   * @return the suggested bean name, or an empty string to use the generated name
   * @see AnnotationBeanNameGenerator
   */
  @AliasFor(annotation = Configuration.class)
  String value() default "";

  /**
   * Auto-configuration classes that should be applied after this one, if present
   * among the candidates.
   *
   * <p>Use {@link #beforeName()} to refer to a class by name instead.
   *
   * @return the classes to apply after this auto-configuration
   */
  @AliasFor(annotation = AutoConfigureBefore.class, attribute = "value")
  Class<?>[] before() default {};

  /**
   * Fully qualified names of auto-configuration classes that should be applied after
   * this one, if present among the candidates.
   *
   * <p>For a nested class, use its binary name, for example
   * {@code com.example.Outer$NestedAutoConfiguration}.
   *
   * @return the names of the classes to apply after this auto-configuration
   */
  @AliasFor(annotation = AutoConfigureBefore.class, attribute = "name")
  String[] beforeName() default {};

  /**
   * Auto-configuration classes that should be applied before this one, if present
   * among the candidates.
   *
   * <p>Use {@link #afterName()} to refer to a class by name instead.
   *
   * @return the classes to apply before this auto-configuration
   */
  @AliasFor(annotation = AutoConfigureAfter.class, attribute = "value")
  Class<?>[] after() default {};

  /**
   * Fully qualified names of auto-configuration classes that should be applied before
   * this one, if present among the candidates.
   *
   * <p>For a nested class, use its binary name, for example
   * {@code com.example.Outer$NestedAutoConfiguration}.
   *
   * @return the names of the classes to apply before this auto-configuration
   */
  @AliasFor(annotation = AutoConfigureAfter.class, attribute = "name")
  String[] afterName() default {};

}
