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

package infra.beans.factory.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import infra.beans.factory.DependenciesBeanPostProcessor;
import infra.beans.factory.config.BeanDefinition;

/**
 * Disables dependency injection into a single bean after instantiation.
 *
 * <p>Apply this annotation to a component class or to a bean factory method.
 * On a factory method, it applies to the returned bean. On a configuration class,
 * it applies to the configuration bean itself. Use {@link DisableAllDependencyInjection}
 * to also cover beans defined by the configuration's factory methods.
 *
 * <p>The container skips {@link DependenciesBeanPostProcessor} callbacks for the
 * affected bean, including {@link Autowired @Autowired} field and method injection.
 * Constructor and factory method arguments are still resolved as usual.
 * {@link EnableDependencyInjection} takes precedence for the same bean.
 *
 * @author <a href="https://github.com/TAKETODAY">Harry Yang</a>
 * @since 1.0
 * @see BeanDefinition#isEnableDependencyInjection()
 * @see DisableAllDependencyInjection
 * @see EnableDependencyInjection
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ ElementType.TYPE, ElementType.METHOD })
public @interface DisableDependencyInjection {

}
