/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

// Modifications Copyright 2017 - 2027 the TODAY authors.

package infra.test.json;

import infra.util.Assert;
import infra.util.ClassUtils;

/**
 * Select a JSON comparison library available to the test class loader.
 *
 * @author Brian Clozel
 * @since 1.0
 */
final class JsonComparatorUtils {

  private static final boolean jsonUnitPresent = ClassUtils.isPresent(
          "net.javacrumbs.jsonunit.core.internal.Diff", JsonComparatorUtils.class);

  private static final boolean jsonAssertPresent = ClassUtils.isPresent(
          "org.skyscreamer.jsonassert.JSONCompare", JsonComparatorUtils.class);

  private JsonComparatorUtils() {
  }

  static JsonComparator forCompareMode(JsonCompareMode compareMode) {
    Assert.notNull(compareMode, "compareMode is required");
    if (jsonUnitPresent) {
      return new JsonUnitJsonComparator(compareMode);
    }
    if (jsonAssertPresent) {
      return JsonAssert.comparator(compareMode);
    }
    throw new IllegalStateException("No JSON assertion library found on the classpath: add JsonUnit " +
            "('net.javacrumbs.json-unit:json-unit-core') or JSONassert ('org.skyscreamer:jsonassert')");
  }

}
