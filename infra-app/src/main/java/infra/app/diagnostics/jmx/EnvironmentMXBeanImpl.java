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

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

import infra.context.properties.source.ConfigurationPropertySources;
import infra.core.env.CompositePropertySource;
import infra.core.env.ConfigurableEnvironment;
import infra.core.env.EnumerablePropertySource;
import infra.core.env.PropertySource;
import infra.origin.Origin;
import infra.origin.OriginLookup;
import infra.origin.PropertySourceOrigin;
import infra.origin.TextResourceOrigin;

final class EnvironmentMXBeanImpl implements EnvironmentMXBean {

  private static final PropertyValueDescriptor KEY_ONLY = new PropertyValueDescriptor(null, null, null, null);

  private final ConfigurableEnvironment environment;

  private final BooleanSupplier available;

  EnvironmentMXBeanImpl(ConfigurableEnvironment environment, BooleanSupplier available) {
    this.environment = environment;
    this.available = available;
  }

  @Override
  public @Nullable EnvironmentDescriptor getEnvironment() {
    if (!this.available.getAsBoolean()) {
      return null;
    }
    try {
      var sources = new ArrayList<PropertySourceDescriptor>();
      getPropertySourcesAsMap().forEach((name, source) -> sources.add(new PropertySourceDescriptor(name, describeProperties(source))));
      return new EnvironmentDescriptor(
              List.of(this.environment.getActiveProfiles()), List.of(this.environment.getDefaultProfiles()), List.copyOf(sources));
    }
    catch (RuntimeException ignored) {
      // Custom property sources can include configuration values in their exceptions.
      throw new IllegalStateException("Could not list property sources");
    }
  }

  private Map<String, PropertySource<?>> getPropertySourcesAsMap() {
    var sources = new LinkedHashMap<String, PropertySource<?>>();
    for (var source : this.environment.getPropertySources()) {
      if (!ConfigurationPropertySources.isAttachedConfigurationPropertySource(source)) {
        extract("", sources, source);
      }
    }
    return sources;
  }

  private static void extract(String prefix, Map<String, PropertySource<?>> sources, PropertySource<?> source) {
    String name = prefix + source.getName();
    if (source instanceof CompositePropertySource composite) {
      for (var child : composite.getPropertySources()) {
        extract(name + ":", sources, child);
      }
    }
    else {
      sources.putIfAbsent(name, source);
    }
  }

  private static @Nullable Map<String, PropertyValueDescriptor> describeProperties(PropertySource<?> source) {
    if (!(source instanceof EnumerablePropertySource<?> enumerable)) {
      return null;
    }
    try {
      var properties = new LinkedHashMap<String, PropertyValueDescriptor>();
      for (String key : enumerable.getPropertyNames()) {
        if (key != null) {
          var location = location(OriginLookup.getOrigin(source, key));
          properties.put(key, location == null ? KEY_ONLY : new PropertyValueDescriptor(null, null, null, location));
        }
      }
      return properties;
    }
    catch (RuntimeException ignored) {
      return null;
    }
  }

  private static @Nullable SourceLocation location(@Nullable Origin origin) {
    if (origin instanceof PropertySourceOrigin propertyOrigin) {
      origin = propertyOrigin.getOrigin();
    }
    if (origin instanceof TextResourceOrigin text) {
      var resource = text.getResource();
      var location = text.getLocation();
      if (resource != null && location != null) {
        try {
          var uri = resource.getURI();
          if ("file".equalsIgnoreCase(uri.getScheme()) && uri.getAuthority() == null
                  && uri.getQuery() == null && uri.getFragment() == null) {
            return new SourceLocation(uri.toASCIIString(), location.getLine(), location.getColumn());
          }
        }
        catch (IOException ignored) {
          // Keep the source name when it has no local file location.
        }
      }
    }
    return null;
  }

}
