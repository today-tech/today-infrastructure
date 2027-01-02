/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

// Modifications Copyright 2017 - 2027 the TODAY authors.

package infra.test.json;

import org.junit.jupiter.api.Test;

import infra.test.classpath.ClassPathExclusions;
import infra.test.json.JsonComparison.Result;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

class JsonComparatorUtilsTests {

  @Test
  void prefersJsonUnitAndKeepsExplicitJsonAssertComparators() {
    assertThat(JsonComparator.of(JsonCompareMode.STRICT)).isInstanceOf(JsonUnitJsonComparator.class);
    assertThat(JsonAssert.comparator(JsonCompareMode.STRICT)).isNotInstanceOf(JsonUnitJsonComparator.class);
    assertCompareModes();
  }

  @Test
  @ClassPathExclusions("jsonassert-*.jar")
  void jsonUnitWorksWithoutJsonAssert() {
    assertCompareModes();
    assertThat(new JsonContent("{\"id\":42}")).isEqualTo("{\"id\":\"${json-unit.any-number}\"}");
  }

  @Test
  @ClassPathExclusions("json-unit-core-*.jar")
  void fallsBackToJsonAssert() {
    assertCompareModes();
    assertThat(JsonComparator.of(JsonCompareMode.STRICT).getClass().getSimpleName()).isEqualTo("JsonAssertJsonComparator");
  }

  @Test
  @ClassPathExclusions({ "json-unit-core-*.jar", "jsonassert-*.jar" })
  void reportsMissingLibrariesAndAllowsCustomComparators() {
    assertThatIllegalStateException().isThrownBy(() -> JsonComparator.of(JsonCompareMode.STRICT))
            .withMessageContainingAll("json-unit-core", "jsonassert");
    assertThat(new JsonContent("{}")).isEqualTo("{}", (expected, actual) -> JsonComparison.match());
  }

  private static void assertCompareModes() {
    JsonComparator lenient = JsonComparator.of(JsonCompareMode.LENIENT);
    JsonComparator strict = JsonComparator.of(JsonCompareMode.STRICT);
    String expected = "{\"items\":[1,2]}";
    String actual = "{\"items\":[2,1],\"extra\":true}";
    lenient.assertIsMatch(expected, actual);
    assertThat(strict.compare(expected, actual).getResult()).isEqualTo(Result.MISMATCH);
    assertThat(lenient.compare(expected, "{\"items\":[1,2,3]}").getResult()).isEqualTo(Result.MISMATCH);
    strict.assertIsMatch(null, null);
    assertThat(strict.compare(null, actual).getResult()).isEqualTo(Result.MISMATCH);
    assertThat(strict.compare(expected, null).getResult()).isEqualTo(Result.MISMATCH);
  }

}
