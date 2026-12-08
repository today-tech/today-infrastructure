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

import java.util.Map;

import infra.app.diagnostics.jmx.EnvironmentMXBean.PropertySourceDescriptor;
import infra.context.properties.source.ConfigurationPropertySources;
import infra.core.env.CompositePropertySource;
import infra.core.env.MapPropertySource;
import infra.core.env.PropertySource;
import infra.core.env.StandardEnvironment;

import static org.assertj.core.api.Assertions.assertThat;

class EnvironmentMXBeanTests {

  @Test
  void keepsNestedSourcePathsAndExactKeysWithoutReturningValues() {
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
    var catalog = diagnostic.getEnvironment();
    assertThat(catalog.activeProfiles()).containsExactly("dev");
    assertThat(catalog.propertySources()).extracting(PropertySourceDescriptor::name)
            .startsWith("outer:nested:first", "outer:second").doesNotContain("configurationProperties");
    assertThat(catalog.propertySources().get(0).properties()).containsOnlyKeys("test.myValue");

    assertThat(catalog.propertySources().get(1).properties()).containsOnlyKeys("test.my-value");
    assertThat(catalog.toString()).doesNotContain("fixture-first-value", "fixture-second-value");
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
        if ("test.key".equals(name)) {
          throw new AssertionError("The catalog must not look up catalog keys in non-enumerable sources");
        }
        return null;
      }
    });
    var diagnostic = new EnvironmentMXBeanImpl(environment, () -> true);
    var catalog = diagnostic.getEnvironment();
    assertThat(catalog.propertySources().subList(0, 2)).allSatisfy(source -> assertThat(source.properties()).isNull());
  }
}
