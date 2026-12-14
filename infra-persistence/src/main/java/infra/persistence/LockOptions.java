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

import infra.util.Assert;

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

  /**
   * An update lock that fails immediately on a conflicting row lock.
   */
  public static final LockOptions FOR_UPDATE_NOWAIT = new LockOptions(LockMode.UPDATE, LockWait.NOWAIT);

  /**
   * A shared lock with the database's default wait behavior.
   */
  public static final LockOptions FOR_SHARE = new LockOptions(LockMode.SHARE, LockWait.DEFAULT);

  /**
   * Create lock options.
   *
   * @param mode the non-null lock strength
   * @param waitPolicy the non-null behavior on a row lock conflict
   * @throws IllegalArgumentException if either argument is {@code null}
   */
  public LockOptions {
    Assert.notNull(mode, "Lock mode is required");
    Assert.notNull(waitPolicy, "Lock wait policy is required");
  }

  /**
   * Return new lock options with the same lock mode and the given wait policy.
   *
   * @param waitPolicy the non-null behavior on a row lock conflict
   * @return the options with the specified wait policy
   * @throws IllegalArgumentException if {@code waitPolicy} is {@code null}
   */
  public LockOptions withWaitPolicy(LockWait waitPolicy) {
    return new LockOptions(mode, waitPolicy);
  }

}
