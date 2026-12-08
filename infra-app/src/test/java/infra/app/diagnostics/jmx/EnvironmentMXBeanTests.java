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
import java.util.Map;

import infra.app.diagnostics.jmx.EnvironmentMXBean.PropertySourceDescriptor;
import infra.context.properties.source.ConfigurationPropertySources;
import infra.core.env.CompositePropertySource;
import infra.core.env.MapPropertySource;
import infra.core.env.PropertySource;
import infra.core.env.StandardEnvironment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

class EnvironmentMXBeanTests {

  @Test
  void resolvesRelaxedNamesAndKeepsNestedSourcePathsWithoutReturningValues() {
    var environment = new StandardEnvironment();
    var nested = new CompositePropertySource("nested");
    nested.addPropertySource(new MapPropertySource("first", Map.of("test.myValue", "fixture-first-value")));
    var outer = new CompositePropertySource("outer");
    outer.addPropertySource(nested);
    outer.addPropertySource(new MapPropertySource("second", Map.of("test.my-value", "fixture-second-value")));
    environment.getPropertySources().addFirst(outer);
    environment.setActiveProfiles("dev");
    ConfigurationPropertySources.attach(environment);

    var diagnostic = new EnvironmentMXBeanImpl(environment, () -> true);
    var catalog = diagnostic.getPropertySourcesCatalogData();
    assertThat(catalog.activeProfiles()).containsExactly("dev");
    assertThat(catalog.propertySources()).extracting(PropertySourceDescriptor::name)
            .startsWith("outer:nested:first", "outer:second").doesNotContain("configurationProperties");
    assertThat(catalog.propertySources().get(0).properties()).containsOnlyKeys("test.myValue");

    var entry = diagnostic.findPropertySourcesData("test.my-value");
    assertThat(entry.property().source()).isEqualTo("outer:nested:first");
    assertThat(entry.property().value()).isNull();
    assertThat(entry.propertySources().get(0).property().value()).isNull();
    assertThat(entry.propertySources().get(1).property().value()).isNull();
    assertThat(entry.toString()).doesNotContain("fixture-first-value", "fixture-second-value");
  }

  @Test
  void handlesNonEnumerableAndBrokenEnumerableSources() {
    var environment = new StandardEnvironment();
    environment.getPropertySources().addFirst(new MapPropertySource("broken", Map.of("test.key", "fixture-value")) {
      @Override
      public String[] getPropertyNames() {
        throw new IllegalStateException("fixture-enumeration-detail");
      }
    });
    environment.getPropertySources().addFirst(new PropertySource<Object>("opaque") {
      @Override
      public Object getProperty(String name) {
        return "test.key".equals(name) ? "fixture-opaque-value" : null;
      }
    });
    var diagnostic = new EnvironmentMXBeanImpl(environment, () -> true);
    var catalog = diagnostic.getPropertySourcesCatalogData();
    assertThat(catalog.propertySources().subList(0, 2)).allSatisfy(source -> assertThat(source.properties()).isNull());
    assertThat(diagnostic.findPropertySourcesData("test.key").property().source()).isEqualTo("opaque");
  }

  @Test
  void rejectsInvalidKeysAndSuppressesSourceExceptionDetails() {
    var environment = new StandardEnvironment();
    environment.getPropertySources().addFirst(new PropertySource<Object>("broken") {
      @Override
      public Object getProperty(String name) {
        throw new IllegalStateException("fixture-private-detail");
      }
    });
    var diagnostic = new EnvironmentMXBeanImpl(environment, () -> true);
    for (String invalid : List.of("", " ", "test\nkey", "x".repeat(513))) {
      assertThatIllegalArgumentException().isThrownBy(() -> diagnostic.findPropertySourcesData(invalid))
              .withMessage("Invalid property name");
    }
    assertThatIllegalStateException().isThrownBy(() -> diagnostic.findPropertySourcesData("test.key"))
            .withMessage("Could not inspect property sources").withNoCause();
  }
}
