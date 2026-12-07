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

/**
 * Disables dependency injection after instantiation for a configuration bean and for
 * beans created by its factory methods, including those in nested configuration classes.
 *
 * <p>Apply this annotation to a configuration class to set the default for those beans.
 * Use {@link EnableDependencyInjection} on a configuration class or a factory method
 * to re-enable injection for that bean only. To disable injection for a single bean,
 * use {@link DisableDependencyInjection} on its class or factory method.
 *
 * <p>For example, {@code firstService} skips field and method injection, while
 * {@code secondService} retains it:
 *
 * <pre>{@code
 * @Configuration
 * @DisableAllDependencyInjection
 * class ServiceConfiguration {
 *
 *   @Component
 *   FirstService firstService() {
 *     return new FirstService();
 *   }
 *
 *   @Component
 *   @EnableDependencyInjection
 *   SecondService secondService() {
 *     return new SecondService();
 *   }
 * }
 * }</pre>
 *
 * @author <a href="https://github.com/TAKETODAY">Harry Yang</a>
 * @since 1.0
 * @see DisableDependencyInjection
 * @see EnableDependencyInjection
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ ElementType.TYPE, ElementType.METHOD })
public @interface DisableAllDependencyInjection {

}
