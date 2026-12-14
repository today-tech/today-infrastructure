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

package infra.persistence;

import java.util.Objects;

/**
 * Options for a pessimistic locking read. Support depends on the database
 * product and version. Entity retrieval methods obtain these options from a
 * {@link LockOptionsSource}.
 *
 * @param mode the requested lock strength
 * @param waitPolicy the behavior on a row lock conflict
 * @author <a href="https://github.com/TAKETODAY">海子 Yang</a>
 * @since 1.0
 */
public record LockOptions(LockMode mode, LockWait waitPolicy) {

  /**
   * An update lock with the database's default wait behavior.
   */
  public static final LockOptions FOR_UPDATE = new LockOptions(LockMode.UPDATE, LockWait.DEFAULT);

  public static final LockOptions FOR_UPDATE_NOWAIT = new LockOptions(LockMode.UPDATE, LockWait.NOWAIT);

  /**
   * Create lock options.
   *
   * @param mode the non-null lock strength
   * @param waitPolicy the non-null behavior on a row lock conflict
   */
  public LockOptions {
    Objects.requireNonNull(mode, "Lock mode is required");
    Objects.requireNonNull(waitPolicy, "Lock wait policy is required");
  }

}
