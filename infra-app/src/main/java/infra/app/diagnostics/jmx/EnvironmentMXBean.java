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
 * Read-only diagnostics for the application's profiles and property sources.
 *
 * @author <a href="https://github.com/TAKETODAY">海子 Yang</a>
 * @since 1.0
 */
@MXBean
public interface EnvironmentMXBean {

  /**
   * List profiles, property sources and enumerable keys, without values.
   *
   * @return the catalog in environment order, or {@code null} before readiness
   */
  @Nullable EnvironmentDescriptor getPropertySourcesCatalogData();

  /**
   * Look up one property's sources without returning its value.
   *
   * @param key the property name to look up
   * @return the report in resolution order, or {@code null} before readiness
   */
  @Nullable EnvironmentEntryDescriptor findPropertySourcesData(String key);

  /**
   * @param activeProfiles the active profiles
   * @param defaultProfiles the default profiles
   * @param propertySources the sources in resolution order
   */
  record EnvironmentDescriptor(List<String> activeProfiles, List<String> defaultProfiles,
          List<PropertySourceDescriptor> propertySources) {
  }

  /**
   * @param name the source name
   * @param properties the enumerable properties without values, or {@code null} if unavailable
   */
  record PropertySourceDescriptor(String name, @Nullable Map<String, PropertyValueDescriptor> properties) {
  }

  /**
   * @param property the effective property, or {@code null} if absent
   * @param activeProfiles the active profiles
   * @param defaultProfiles the default profiles
   * @param propertySources all sources in resolution order
   */
  record EnvironmentEntryDescriptor(@Nullable PropertySummaryDescriptor property,
          List<String> activeProfiles, List<String> defaultProfiles, List<PropertySourceEntryDescriptor> propertySources) {
  }

  /**
   * @param source the effective source name
   * @param value the property value, omitted in diagnostics
   */
  record PropertySummaryDescriptor(String source, @Nullable String value) {
  }

  /**
   * @param name the source name
   * @param property the property descriptor, or {@code null} if this source does not define the key
   */
  record PropertySourceEntryDescriptor(String name, @Nullable PropertyValueDescriptor property) {
  }

  /**
   * @param value the property value, omitted in diagnostics
   * @param origin the property's origin, when available
   * @param originParents the parent origins, or {@code null} if absent
   * @param location the local file location, if known
   */
  record PropertyValueDescriptor(@Nullable String value, @Nullable String origin,
          @Nullable List<String> originParents, @Nullable SourceLocation location) {
  }

  /**
   * @param uri the local file URI
   * @param line the zero-based line number
   * @param column the zero-based column number
   */
  record SourceLocation(String uri, int line, int column) {
  }
}
