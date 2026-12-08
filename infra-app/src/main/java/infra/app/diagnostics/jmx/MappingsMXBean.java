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

import java.util.List;

import javax.management.MXBean;

/**
 * Read-only view of registered MVC handler methods.
 *
 * @author <a href="https://github.com/TAKETODAY">海子 Yang</a>
 * @since 1.0
 */
@MXBean
public interface MappingsMXBean {

  /**
   * Return the currently registered MVC handler methods.
   *
   * @return the mappings, or {@code null} if unavailable
   */
  @Nullable MappingsDescriptor getMappingsData();

  /**
   * @param mappings the registered MVC handler methods
   */
  record MappingsDescriptor(List<MappingDescriptor> mappings) {
  }

  /**
   * @param contextId the owning context ID
   * @param mappingBean the handler mapping bean name
   * @param predicate the full request predicate for display
   * @param patterns the request path patterns
   * @param methods the HTTP methods, empty if unconstrained
   * @param params the parameter conditions
   * @param headers the header conditions
   * @param consumes the content type conditions
   * @param produces the response media type conditions
   * @param className the handler class name
   * @param methodName the handler method name
   * @param parameterTypes the handler parameter types, in declaration order
   */
  record MappingDescriptor(String contextId, String mappingBean, String predicate, List<String> patterns,
          List<String> methods, List<String> params, List<String> headers, List<String> consumes, List<String> produces,
          String className, String methodName, List<String> parameterTypes) {
  }
}
