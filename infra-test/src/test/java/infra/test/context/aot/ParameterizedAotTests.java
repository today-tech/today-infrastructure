/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

// Modifications Copyright 2017 - 2027 the TODAY authors.

package infra.test.context.aot;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.Parameter;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.provider.ValueSource;

import infra.beans.factory.annotation.Value;
import infra.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

@ParameterizedClass
@ValueSource(strings = { "one", "two" })
class ParameterizedAotTests extends AbstractParameterizedAotTests {

  @Parameter
  String value;

  @Nested
  class NestedTests {

    @Nested
    @TestPropertySource(properties = "nested=true")
    class DoublyNestedTests {

      @Test
      void usesNestedConfiguration(@Value("${nested}") boolean nested) {
        assertThat(nested).isTrue();
        assertThat(value).isIn("one", "two");
      }
    }
  }

  class Helper {
  }

}
