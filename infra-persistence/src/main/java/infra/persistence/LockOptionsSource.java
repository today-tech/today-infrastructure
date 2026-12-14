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

import org.jspecify.annotations.Nullable;

/**
 * An example or {@link infra.persistence.query.QueryStatement} that supplies lock
 * options for entity retrieval. When an example and the query built from it both
 * supply options, the example takes precedence.
 *
 * <p>When options are supplied, the query must render them as specified by
 * {@link infra.persistence.query.QueryStatement#render} and run in an existing
 * read-write JDBC transaction for the same data source.
 * Locks last until that transaction ends. A locking
 * {@code findFirst} caps the SQL limit at one. Rows skipped by an offset, index
 * records, or scanned ranges may also be locked depending on the database.
 * These options are not used by count, pagination, or mutation operations.
 *
 * <p>If the options are stored in a mapped bean property, mark that property
 * {@link infra.persistence.annotation.Transient @Transient} to exclude it from
 * the example's filter predicates.
 *
 * @author <a href="https://github.com/TAKETODAY">海子 Yang</a>
 * @since 1.0
 */
@FunctionalInterface
public interface LockOptionsSource {

  /**
   * Return the requested lock, or {@code null} if this source requests no lock.
   *
   * @return the requested lock options, if any
   */
  @Nullable
  LockOptions lockOptions();

}
