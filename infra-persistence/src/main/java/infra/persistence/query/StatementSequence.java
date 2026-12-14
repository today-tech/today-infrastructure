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

package infra.persistence.query;

import infra.persistence.platform.Platform;
import infra.persistence.sql.SimpleSelect;

/**
 * Represents a single SQL statement that can be rendered for a database platform.
 *
 * <p>Implementations assemble the statement's clauses and use the supplied
 * {@link Platform} for dialect-specific syntax such as identifier quoting,
 * pagination, and locking. Rendering produces SQL text only; callers bind any
 * {@code ?} placeholders separately before executing the statement.
 *
 * <p>For example, a {@link SimpleSelect} can render a parameterized query:
 * <pre>{@code
 * StatementSequence select = new SimpleSelect("users")
 *     .addColumn("id")
 *     .addRestriction("status");
 * String sql = select.toStatementString(Platform.generic());
 * // SELECT id FROM users WHERE status = ?
 * }</pre>
 *
 * @author <a href="https://github.com/TAKETODAY">Harry Yang</a>
 * @see QueryStatement
 * @see ParameterSource
 * @since 1.0
 */
public interface StatementSequence {

  /**
   * Render this statement as SQL for the given database platform.
   *
   * @param platform the platform that supplies the SQL dialect
   * @return the rendered SQL, including any parameter placeholders
   * @throws UnsupportedOperationException if the platform cannot render a requested feature
   */
  String toStatementString(Platform platform);

}
