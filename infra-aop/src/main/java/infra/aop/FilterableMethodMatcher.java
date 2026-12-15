/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

// Modifications Copyright 2017 - 2026 the TODAY authors.

package infra.aop;

import org.jspecify.annotations.Nullable;

/**
 * Extended interface for pre-filtering of union/intersection arrangements.
 *
 * @since 1.0
 */
interface FilterableMethodMatcher extends MethodMatcher {

  /**
   * Return a filtered variant of this MethodMatcher for the
   * given target class, if applicable.
   *
   * @param targetClass the target class to filter for
   * @return a filtered MethodMatcher (can be this MethodMatcher as-is),
   * or {@code null} if no applicable MethodMatcher remains
   */
  @Nullable MethodMatcher forTargetClass(Class<?> targetClass);
}
