/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

// Modifications Copyright 2017 - 2027 the TODAY authors.

package infra.test.json;

import net.javacrumbs.jsonunit.core.Configuration;
import net.javacrumbs.jsonunit.core.Option;
import net.javacrumbs.jsonunit.core.internal.Diff;

import org.jspecify.annotations.Nullable;

/**
 * JSON comparison backed by JsonUnit. Lenient comparisons ignore extra fields
 * and array ordering while still checking the number of array elements.
 *
 * @author Brian Clozel
 * @since 1.0
 */
final class JsonUnitJsonComparator implements JsonComparator {

  private final Configuration configuration;

  JsonUnitJsonComparator(JsonCompareMode compareMode) {
    this.configuration = (compareMode == JsonCompareMode.LENIENT ?
            Configuration.empty().withOptions(Option.IGNORING_EXTRA_FIELDS, Option.IGNORING_ARRAY_ORDER) :
            Configuration.empty());
  }

  @Override
  public JsonComparison compare(@Nullable String expectedJson, @Nullable String actualJson) {
    if (actualJson == null) {
      return expectedJson == null ? JsonComparison.match() : JsonComparison.mismatch("Expected null JSON");
    }
    if (expectedJson == null) {
      return JsonComparison.mismatch("Expected non-null JSON");
    }
    Diff diff = Diff.create(expectedJson, actualJson, "actual", "", this.configuration);
    return diff.similar() ? JsonComparison.match() : JsonComparison.mismatch(diff.differences());
  }

}
