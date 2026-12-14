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

import java.sql.PreparedStatement;
import java.sql.SQLException;

import infra.logging.LogMessage;
import infra.persistence.DebugDescriptive;
import infra.persistence.EntityManager;
import infra.persistence.EntityMetadata;
import infra.persistence.IllegalEntityException;
import infra.persistence.sql.Restrictions;
import infra.persistence.sql.SimpleSelect;

/**
 * Selects at most one row by matching the target entity's mapped ID column
 * against a supplied identifier.
 *
 * <p>The same {@linkplain EntityMetadata#idProperty() effective ID property}
 * supplies the column name for the equality predicate and the type handler
 * for binding the identifier to its single {@code ?} placeholder.
 *
 * @author <a href="https://github.com/TAKETODAY">Harry Yang</a>
 * @see EntityManager#findById(Class, Object)
 * @since 1.0
 */
public class FindByIdQuery extends SimpleSelectQueryStatement implements QueryStatement, DebugDescriptive {
  private final Object id;

  /**
   * Create a query for the given identifier.
   *
   * @param id the identifier value to bind using the target entity's ID mapping
   */
  public FindByIdQuery(Object id) {
    this.id = id;
  }

  /**
   * Add the ID equality predicate and limit the select to one row.
   *
   * @param context the rendering context for the target entity
   * @param select the select to customize
   * @throws IllegalEntityException if the target entity has no ID property
   */
  @Override
  protected void renderInternal(RenderContext context, SimpleSelect select) {
    select.addRestriction(Restrictions.equal(context.metadata().idProperty().getColumnName()));
    select.limit(1);
  }

  /**
   * Bind the identifier using the target entity's ID property.
   *
   * @param metadata the target entity metadata used for rendering
   * @param statement the statement to bind the identifier to
   * @param parameterIndex the JDBC index of the ID placeholder, starting at {@code 1}
   * @return the index immediately after the bound ID parameter
   * @throws SQLException if JDBC parameter binding fails
   * @throws IllegalEntityException if the target entity has no ID property
   */
  @Override
  public int setParameter(EntityMetadata metadata, PreparedStatement statement, int parameterIndex) throws SQLException {
    metadata.idProperty().setParameter(statement, parameterIndex, id);
    return parameterIndex + 1;
  }

  @Override
  public String getDescription() {
    return "Fetch entity By ID";
  }

  @Override
  public Object getDebugLogMessage() {
    return LogMessage.format("Query entity using ID: '{}'", id);
  }
}
