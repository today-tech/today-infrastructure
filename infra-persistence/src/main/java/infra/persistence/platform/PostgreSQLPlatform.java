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

package infra.persistence.platform;

import infra.persistence.LockOptions;

/**
 * SQL platform for PostgreSQL.
 *
 * @author <a href="https://github.com/TAKETODAY">海子 Yang</a>
 * @since 1.0
 */
public class PostgreSQLPlatform extends Platform {

  private final boolean lockingReadsSupported;

  /**
   * Create a PostgreSQL platform. Locking reads require PostgreSQL 9.5 or later.
   */
  public PostgreSQLPlatform() {
    this(true);
  }

  PostgreSQLPlatform(boolean lockingReadsSupported) {
    this.lockingReadsSupported = lockingReadsSupported;
  }

  /**
   * {@inheritDoc}
   *
   * <p>Supports locking reads on PostgreSQL 9.5 and later.
   */
  @Override
  public String getLockingReadClause(LockOptions options) {
    if (!lockingReadsSupported) {
      return super.getLockingReadClause(options);
    }
    return renderLockingReadClause(options);
  }

}
