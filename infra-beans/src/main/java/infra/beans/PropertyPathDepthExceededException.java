/*
 * Copyright and licensing information for this source code can be found in
 * the NOTICE and LICENSE files distributed with this project.
 */

// Modifications Copyright 2017 - 2026 the TODAY authors.

package infra.beans;

import java.beans.PropertyChangeEvent;

/**
 * Exception thrown when the nesting depth of a property path exceeds the configured maximum.
 * The reported {@linkplain #getPropertyPath() property path} contains only the
 * leading portion up to the point where the limit was exceeded.
 *
 * @author Sam Brannen
 * @see PropertyPath.Options#withMaxNestedPathDepth(int)
 * @see ConfigurablePropertyAccessor#setMaxNestedPathDepth(int)
 * @since 1.0
 */
@SuppressWarnings("serial")
public class PropertyPathDepthExceededException extends InvalidPropertyPathException {

  private final int maxNestedPathDepth;

  /**
   * Create an exception for a property path that exceeds the configured limit.
   *
   * @param propertyPath the leading portion of the offending path
   * @param maxNestedPathDepth the configured maximum nesting depth
   */
  public PropertyPathDepthExceededException(String propertyPath, int maxNestedPathDepth) {
    super(propertyPath, "nesting depth exceeds the maximum of " + maxNestedPathDepth);
    this.maxNestedPathDepth = maxNestedPathDepth;
  }

  /**
   * Associate the original parsing failure with an attempted property change.
   * The event retains the complete property name, while the reported property
   * path retains only the leading portion from the cause.
   *
   * @param event the property change event
   * @param cause the original parsing failure
   */
  public PropertyPathDepthExceededException(PropertyChangeEvent event, PropertyPathDepthExceededException cause) {
    super(event, cause);
    this.maxNestedPathDepth = cause.maxNestedPathDepth;
  }

  /** Return the configured maximum nesting depth that was exceeded. */
  public int getMaxNestedPathDepth() {
    return this.maxNestedPathDepth;
  }
}
