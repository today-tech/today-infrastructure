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
import java.util.Map;

import javax.management.MXBean;

/**
 * Read-only diagnostics for application beans.
 *
 * @author <a href="https://github.com/TAKETODAY">海子 Yang</a>
 * @since 1.0
 */
@MXBean
public interface BeansMXBean {

  /**
   * Describe local beans without initializing lazy beans or factory beans.
   *
   * @return the snapshot, or {@code null} before the application is ready
   */
  @Nullable BeansDescriptor getBeansSnapshotData();

  /**
   * @param contexts the bean descriptions keyed by application context ID
   */
  record BeansDescriptor(Map<String, ContextBeansDescriptor> contexts) {
  }

  /**
   * @param beans the local beans keyed by name
   * @param parentId the parent context ID, or {@code null} if absent
   */
  record ContextBeansDescriptor(Map<String, BeanDescriptor> beans, @Nullable String parentId) {
  }

  /**
   * @param aliases the bean aliases
   * @param scope the bean scope
   * @param type the bean class name, or {@code null} if unknown
   * @param resource the resource description, or {@code null} if unknown
   * @param dependencies the names of recorded dependencies
   */
  record BeanDescriptor(List<String> aliases, String scope, @Nullable String type, @Nullable String resource,
          List<String> dependencies) {
  }
}
