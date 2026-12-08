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

import infra.context.properties.source.ConfigurationPropertyName;
import infra.context.properties.source.ConfigurationPropertySource;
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
  public @Nullable EnvironmentDescriptor getPropertySourcesCatalogData() {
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

  @Override
  public @Nullable EnvironmentEntryDescriptor findPropertySourcesData(String key) {
    if (!this.available.getAsBoolean()) {
      return null;
    }
    if (key.isBlank() || key.length() > 512 || key.chars().anyMatch(Character::isISOControl)) {
      throw new IllegalArgumentException("Invalid property name");
    }
    try {
      var sources = new ArrayList<PropertySourceEntryDescriptor>();
      PropertySummaryDescriptor summary = null;
      boolean attached = this.environment.getPropertySources().stream()
              .anyMatch(ConfigurationPropertySources::isAttachedConfigurationPropertySource);
      var configurationName = attached ? ConfigurationPropertyName.ofIfValid(key) : null;
      for (var entry : getPropertySourcesAsMap().entrySet()) {
        String name = entry.getKey();
        var property = describeProperty(entry.getValue(), key, configurationName);
        sources.add(new PropertySourceEntryDescriptor(name, property));
        if (summary == null && property != null) {
          summary = new PropertySummaryDescriptor(name, null);
        }
      }
      return new EnvironmentEntryDescriptor(summary,
              List.of(this.environment.getActiveProfiles()), List.of(this.environment.getDefaultProfiles()), List.copyOf(sources));
    }
    catch (RuntimeException ignored) {
      // A custom source can include configuration values in its exceptions.
      throw new IllegalStateException("Could not inspect property sources");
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
          properties.put(key, KEY_ONLY);
        }
      }
      return properties;
    }
    catch (RuntimeException ignored) {
      return null;
    }
  }

  private static @Nullable PropertyValueDescriptor describeProperty(PropertySource<?> source, String key,
          @Nullable ConfigurationPropertyName configurationName) {
    Origin origin;
    if (configurationName != null && !configurationName.isEmpty()) {
      var configurationSource = ConfigurationPropertySource.from(source);
      if (configurationSource == null) {
        return null;
      }
      if (source instanceof OriginLookup<?> lookup) {
        configurationSource = configurationSource.withPrefix(lookup.getPrefix());
      }
      var property = configurationSource.getConfigurationProperty(configurationName);
      if (property == null) {
        return null;
      }
      origin = property.getOrigin();
      if (origin == null) {
        origin = PropertySourceOrigin.get(source, key);
      }
    }
    else if (source.containsProperty(key)) {
      origin = PropertySourceOrigin.get(source, key);
    }
    else {
      return null;
    }
    var parents = Origin.parentsFrom(origin);
    return new PropertyValueDescriptor(null, origin.toString(),
            parents.isEmpty() ? null : parents.stream().map(Origin::toString).toList(), location(origin));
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
