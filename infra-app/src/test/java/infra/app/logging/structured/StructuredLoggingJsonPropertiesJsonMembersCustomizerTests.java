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
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

import infra.app.json.JsonWriter.Members;
import infra.app.json.JsonWriter.NameProcessor;
import infra.app.json.JsonWriter;
import infra.util.Instantiator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

/**
 * Tests for {@link StructuredLoggingJsonPropertiesJsonMembersCustomizer}.
 *
 * @author Phillip Webb
 * @author Yanming Zhou
 */
@ExtendWith(MockitoExtension.class)
class StructuredLoggingJsonPropertiesJsonMembersCustomizerTests {

  @Mock
  @SuppressWarnings("rawtypes")
  private Instantiator instantiator;

  @Test
  void customizeWhenHasExcludeFiltersMember() {
    StructuredLoggingJsonProperties properties = new StructuredLoggingJsonProperties(Collections.emptySet(),
        Set.of("a"), Collections.emptyMap(), Collections.emptyMap(), null, null, null);
    StructuredLoggingJsonPropertiesJsonMembersCustomizer customizer = new StructuredLoggingJsonPropertiesJsonMembersCustomizer(
        this.instantiator, properties, false);
    assertThat(writeSampleJson(customizer)).doesNotContain("a").contains("b");
  }

  @Test
  void customizeWhenHasIncludeFiltersOtherMembers() {
    StructuredLoggingJsonProperties properties = new StructuredLoggingJsonProperties(Set.of("a"),
        Collections.emptySet(), Collections.emptyMap(), Collections.emptyMap(), null, null, null);
    StructuredLoggingJsonPropertiesJsonMembersCustomizer customizer = new StructuredLoggingJsonPropertiesJsonMembersCustomizer(
        this.instantiator, properties, false);
    assertThat(writeSampleJson(customizer)).contains("a")
      .doesNotContain("b")
      .doesNotContain("c")
      .doesNotContain("d");
  }

  @Test
  void customizeWhenHasIncludeAndExcludeFiltersMembers() {
    StructuredLoggingJsonProperties properties = new StructuredLoggingJsonProperties(Set.of("a", "b"), Set.of("b"),
        Collections.emptyMap(), Collections.emptyMap(), null, null, null);
    StructuredLoggingJsonPropertiesJsonMembersCustomizer customizer = new StructuredLoggingJsonPropertiesJsonMembersCustomizer(
        this.instantiator, properties, false);
    assertThat(writeSampleJson(customizer)).contains("a")
      .doesNotContain("b")
      .doesNotContain("c")
      .doesNotContain("d");
  }

  @Test
  void customizeWhenHasRenameRenamesMember() {
    StructuredLoggingJsonProperties properties = new StructuredLoggingJsonProperties(Collections.emptySet(),
        Collections.emptySet(), Map.of("a", "z"), Collections.emptyMap(), null, null, null);
    StructuredLoggingJsonPropertiesJsonMembersCustomizer customizer = new StructuredLoggingJsonPropertiesJsonMembersCustomizer(
        this.instantiator, properties, false);
    assertThat(writeSampleJson(customizer)).contains("\"z\":\"a\"");
  }

  @Test
  void customizeWhenHasAddAddsMember() {
    StructuredLoggingJsonProperties properties = new StructuredLoggingJsonProperties(Collections.emptySet(),
        Collections.emptySet(), Collections.emptyMap(), Map.of("z", "z"), null, null, null);
    StructuredLoggingJsonPropertiesJsonMembersCustomizer customizer = new StructuredLoggingJsonPropertiesJsonMembersCustomizer(
        this.instantiator, properties, false);
    assertThat(writeSampleJson(customizer)).contains("\"z\":\"z\"");
  }

  @Test
  void customizeWhenHasNestedAddAddsMember() {
    StructuredLoggingJsonProperties properties = new StructuredLoggingJsonProperties(Collections.emptySet(),
        Collections.emptySet(), Collections.emptyMap(), Map.of("y.z", "yz"), null, null, null);
    StructuredLoggingJsonPropertiesJsonMembersCustomizer customizer = new StructuredLoggingJsonPropertiesJsonMembersCustomizer(
        this.instantiator, properties, true);
    assertThat(writeSampleJson(customizer)).contains("\"y\":{\"z\":\"yz\"}");
  }

  @Test
  @SuppressWarnings("unchecked")
  void customizeWhenHasCustomizerCustomizesMember() {
    StructuredLoggingJsonMembersCustomizer<?> uppercaseCustomizer = (members) -> members
      .applyingNameProcessor(NameProcessor.of(value -> value.toUpperCase(java.util.Locale.ROOT)));
    given(this.instantiator.instantiateTypes(List.of(TestCustomizer.class))).willReturn(List.of(uppercaseCustomizer));
    StructuredLoggingJsonProperties properties = new StructuredLoggingJsonProperties(Collections.emptySet(),
        Collections.emptySet(), Collections.emptyMap(), Collections.emptyMap(), null, null,
        Set.of(TestCustomizer.class));
    StructuredLoggingJsonPropertiesJsonMembersCustomizer customizer = new StructuredLoggingJsonPropertiesJsonMembersCustomizer(
        this.instantiator, properties, false);
    assertThat(writeSampleJson(customizer)).contains("\"A\":\"a\"");
  }

  @Test
  @SuppressWarnings("unchecked")
  void customizeWhenHasCustomizersCustomizesMember() {
    given(this.instantiator.instantiateTypes(org.mockito.ArgumentMatchers.argThat(
            types -> Set.copyOf(types).equals(Set.of(FooCustomizer.class, BarCustomizer.class)))))
            .willReturn(List.of(new FooCustomizer(), new BarCustomizer()));
    StructuredLoggingJsonProperties properties = new StructuredLoggingJsonProperties(Collections.emptySet(),
        Collections.emptySet(), Collections.emptyMap(), Collections.emptyMap(), null, null,
        Set.of(FooCustomizer.class, BarCustomizer.class));
    StructuredLoggingJsonPropertiesJsonMembersCustomizer customizer = new StructuredLoggingJsonPropertiesJsonMembersCustomizer(
        this.instantiator, properties, false);
    assertThat(writeSampleJson(customizer)).contains("\"foo\":\"foo\"").contains("\"bar\":\"bar\"");
  }

  @SuppressWarnings({ "rawtypes", "unchecked" })
  private String writeSampleJson(StructuredLoggingJsonMembersCustomizer customizer) {
    return JsonWriter.of((members) -> {
      members.add("a", "a");
      members.add("b", "b");
      members.add("c", "c");
      customizer.customize(members);
    }).writeToString(new Object());
  }

  static class TestCustomizer implements StructuredLoggingJsonMembersCustomizer<String> {

    @Override
    public void customize(Members<String> members) {
    }

  }

  static class FooCustomizer implements StructuredLoggingJsonMembersCustomizer<String> {

    @Override
    public void customize(Members<String> members) {
      members.add("foo", "foo");
    }

  }

  static class BarCustomizer implements StructuredLoggingJsonMembersCustomizer<String> {

    @Override
    public void customize(Members<String> members) {
      members.add("bar", "bar");
    }

  }

}
