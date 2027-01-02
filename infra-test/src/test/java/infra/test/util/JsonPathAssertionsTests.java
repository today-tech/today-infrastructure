/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

// Modifications Copyright 2017 - 2027 the TODAY authors.

package infra.test.util;

import org.junit.jupiter.api.Test;

import infra.core.ParameterizedTypeReference;
import infra.test.web.support.AbstractJsonPathAssertions;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link AbstractJsonPathAssertions}.
 *
 * @author Sébastien Deleuze
 */
class JsonPathAssertionsTests {

  private final TestJsonPathAssertions assertions = new TestJsonPathAssertions("{\"name\": null}", "$.name");

  @Test
  void valueWithNull() {
    assertions.value(value -> assertThat(value).isNull());
  }

  @Test
  void valueWithTargetTypeAndNull() {
    assertions.value(String.class, value -> assertThat(value).isNull());
  }

  @Test
  void valueWithParameterizedTypeAndNull() {
    assertions.value(new ParameterizedTypeReference<String>() { }, value -> assertThat(value).isNull());
  }

  private static class TestJsonPathAssertions extends AbstractJsonPathAssertions<Object> {

    TestJsonPathAssertions(String content, String expression) {
      super("", content, expression, JsonPathExpectationsHelperTests.JACKSON_MAPPING_CONFIGURATION);
    }
  }

}
