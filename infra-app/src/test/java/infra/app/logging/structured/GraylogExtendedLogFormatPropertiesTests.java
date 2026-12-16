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

package infra.app.logging.structured;

import org.junit.jupiter.api.Test;

import infra.aot.hint.RuntimeHints;
import infra.aot.hint.RuntimeHintsRegistrar;
import infra.aot.hint.predicate.RuntimeHintsPredicates;
import infra.app.json.JsonWriter;
import infra.app.logging.structured.GraylogExtendedLogFormatProperties.GraylogExtendedLogFormatPropertiesRuntimeHints;
import infra.app.logging.structured.GraylogExtendedLogFormatProperties.Service;
import infra.beans.factory.aot.AotServices;
import infra.test.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link GraylogExtendedLogFormatProperties}.
 *
 * @author Samuel Lissner
 * @author Phillip Webb
 */
class GraylogExtendedLogFormatPropertiesTests {

  @Test
  void getBindsFromEnvironment() {
    MockEnvironment environment = new MockEnvironment();
    environment.setProperty("logging.structured.gelf.host", "spring");
    environment.setProperty("logging.structured.gelf.service.version", "1.2.3");
    GraylogExtendedLogFormatProperties properties = GraylogExtendedLogFormatProperties.get(environment);
    assertThat(properties).isEqualTo(new GraylogExtendedLogFormatProperties("spring", new Service("1.2.3")));
  }

  @Test
  void getUsesLegacyServiceNameOnlyWhenHostIsMissing() {
    MockEnvironment environment = new MockEnvironment();
    environment.setProperty("app.name", "application");
    environment.setProperty("logging.structured.gelf.service.name", "legacy");
    assertThat(GraylogExtendedLogFormatProperties.get(environment).host()).isEqualTo("legacy");

    environment.setProperty("logging.structured.gelf.host", "explicit");
    assertThat(GraylogExtendedLogFormatProperties.get(environment).host()).isEqualTo("explicit");
  }

  @Test
  void getBindsFromEnvironmentWhenHostIsPresentAndServiceIsMissing() {
    MockEnvironment environment = new MockEnvironment();
    environment.setProperty("logging.structured.gelf.host", "spring");
    GraylogExtendedLogFormatProperties properties = GraylogExtendedLogFormatProperties.get(environment);
    assertThat(properties).isEqualTo(new GraylogExtendedLogFormatProperties("spring", new Service(null)));
  }

  @Test
  void getBindsFromEnvironmentWhenHostIsPresentAndServiceIsMissingUsesApplicationVersion() {
    MockEnvironment environment = new MockEnvironment();
    environment.setProperty("logging.structured.gelf.host", "spring");
    environment.setProperty("app.version", "1.2.3");
    GraylogExtendedLogFormatProperties properties = GraylogExtendedLogFormatProperties.get(environment);
    assertThat(properties).isEqualTo(new GraylogExtendedLogFormatProperties("spring", new Service("1.2.3")));
  }

  @Test
  void getBindsFromEnvironmentWhenVersionIsPresentAndHostIsMissingUsesApplicationName() {
    MockEnvironment environment = new MockEnvironment();
    environment.setProperty("app.name", "spring");
    environment.setProperty("logging.structured.gelf.service.version", "1.2.3");
    GraylogExtendedLogFormatProperties properties = GraylogExtendedLogFormatProperties.get(environment);
    assertThat(properties).isEqualTo(new GraylogExtendedLogFormatProperties("spring", new Service("1.2.3")));
  }

  @Test
  void getWhenNoServiceNameUsesApplicationName() {
    MockEnvironment environment = new MockEnvironment();
    environment.setProperty("app.name", "spring");
    GraylogExtendedLogFormatProperties properties = GraylogExtendedLogFormatProperties.get(environment);
    assertThat(properties).isEqualTo(new GraylogExtendedLogFormatProperties("spring", new Service(null)));
  }

  @Test
  void getWhenNoServiceVersionUsesApplicationVersion() {
    MockEnvironment environment = new MockEnvironment();
    environment.setProperty("app.version", "1.2.3");
    GraylogExtendedLogFormatProperties properties = GraylogExtendedLogFormatProperties.get(environment);
    assertThat(properties).isEqualTo(new GraylogExtendedLogFormatProperties(null, new Service("1.2.3")));
  }

  @Test
  void getWhenNoPropertiesToBind() {
    MockEnvironment environment = new MockEnvironment();
    GraylogExtendedLogFormatProperties properties = GraylogExtendedLogFormatProperties.get(environment);
    assertThat(properties).isEqualTo(new GraylogExtendedLogFormatProperties(null, new Service(null)));
  }

  @Test
  void addToJsonMembersCreatesValidJson() {
    GraylogExtendedLogFormatProperties properties = new GraylogExtendedLogFormatProperties("spring",
            new Service("1.2.3"));
    JsonWriter<GraylogExtendedLogFormatProperties> writer = JsonWriter.of(properties::jsonMembers);
    assertThat(writer.writeToString(properties)).isEqualTo("{\"host\":\"spring\",\"_service_version\":\"1.2.3\"}");
  }

  @Test
  void shouldRegisterRuntimeHints() throws Exception {
    RuntimeHints hints = new RuntimeHints();
    new GraylogExtendedLogFormatPropertiesRuntimeHints().registerHints(hints, getClass().getClassLoader());
    assertThat(RuntimeHintsPredicates.reflection().onType(GraylogExtendedLogFormatProperties.class)).accepts(hints);
    assertThat(RuntimeHintsPredicates.reflection()
            .onConstructorInvocation(
                    GraylogExtendedLogFormatProperties.class.getConstructor(String.class, Service.class)))
            .accepts(hints);
    assertThat(RuntimeHintsPredicates.reflection().onType(Service.class)).accepts(hints);
    assertThat(RuntimeHintsPredicates.reflection()
            .onConstructorInvocation(GraylogExtendedLogFormatProperties.Service.class.getConstructor(String.class)))
            .accepts(hints);
  }

  @Test
  void graylogExtendedLogFormatPropertiesRuntimeHintsIsRegistered() {
    assertThat(AotServices.factories().load(RuntimeHintsRegistrar.class))
            .anyMatch(GraylogExtendedLogFormatPropertiesRuntimeHints.class::isInstance);
  }

}
