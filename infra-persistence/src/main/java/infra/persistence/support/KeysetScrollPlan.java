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

package infra.persistence.support;

import org.jspecify.annotations.Nullable;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import infra.persistence.EntityMetadata;
import infra.persistence.EntityProperty;
import infra.persistence.Order;
import infra.persistence.Scroll;
import infra.persistence.ScrollPageable;
import infra.persistence.ScrollPosition;
import infra.persistence.platform.Platform;
import infra.persistence.query.QueryCondition;
import infra.persistence.sql.OrderSpec;
import infra.persistence.sql.Restriction;
import infra.persistence.sql.Restrictions;
import infra.persistence.sql.SimpleSelect;

/**
 * Plans a single keyset query so the ordering, continuation predicate, parameter
 * binding, and positions returned to the caller all use the same keys.
 *
 * @author <a href="https://github.com/TAKETODAY">海子 Yang</a>
 * @since 1.0
 */
final class KeysetScrollPlan {

  private final EntityMetadata metadata;

  private final QueryCondition condition;

  private final int pageSize;

  private final KeysetOrder order;

  private final @Nullable List<ScrollPosition.Entry> cursor;

  private KeysetScrollPlan(EntityMetadata metadata, QueryCondition condition, int pageSize,
          KeysetOrder order, @Nullable List<ScrollPosition.Entry> cursor) {
    this.metadata = metadata;
    this.condition = condition;
    this.pageSize = pageSize;
    this.order = order;
    this.cursor = cursor;
  }

  static KeysetScrollPlan create(EntityMetadata metadata, QueryCondition condition, ScrollPageable pageable) {
    ScrollPosition examplePosition = condition.scrollPosition(metadata);
    ScrollPosition position = pageable.position();
    if (examplePosition != null) {
      if (position != null) {
        throw new IllegalArgumentException("Scroll position must be supplied by either the example or ScrollPageable, not both");
      }
      position = examplePosition;
    }

    KeysetOrder order = KeysetOrder.resolve(metadata, condition.resolveOrderByClause(metadata), position);
    List<ScrollPosition.Entry> cursor = position == null || position.isInitial() ? null : position.cursor();
    if (cursor != null) {
      order.validateCursor(cursor);
    }
    return new KeysetScrollPlan(metadata, condition, pageable.pageSize(), order, cursor);
  }

  int rowLimit() {
    return pageSize + 1;
  }

  String render(Platform platform) {
    List<Restriction> restrictions = condition.collectRestrictions(metadata);
    if (cursor != null) {
      restrictions.add(order.afterCursor());
    }

    SimpleSelect select = new SimpleSelect(metadata.getTableName(),
            Arrays.asList(metadata.getColumnNames(true)), restrictions)
            .limit(rowLimit());
    order.applyTo(select);
    return select.toStatementString(platform);
  }

  void bind(PreparedStatement statement) throws SQLException {
    int index = condition.setParameter(metadata, statement);
    if (cursor != null) {
      order.bindCursor(statement, index, cursor);
    }
  }

  <T> Scroll<T> window(List<T> rows) {
    for (T row : rows) {
      order.validateRow(row);
    }
    boolean hasNext = rows.size() > pageSize;
    return new ListScroll<>(hasNext ? rows.subList(0, pageSize) : rows, !hasNext, order);
  }

  private record KeysetSort(EntityProperty property, Order direction) {
  }

  private record KeysetOrder(List<KeysetSort> keys) {

    static KeysetOrder resolve(EntityMetadata metadata, OrderSpec orderSpec, @Nullable ScrollPosition position) {
      ArrayList<KeysetSort> keys = new ArrayList<>();
      if (!orderSpec.isEmpty()) {
        for (OrderSpec.Part part : orderSpec.parts()) {
          if (!(part instanceof OrderSpec.Item item)) {
            throw new IllegalArgumentException("Keyset pagination requires mapped sort columns, not raw SQL fragments");
          }
          EntityProperty property = metadata.findProperty(item.column());
          if (property == null) {
            throw new IllegalArgumentException("Unknown keyset sort property: " + item.column());
          }
          for (KeysetSort key : keys) {
            if (key.property() == property) {
              throw new IllegalArgumentException("Duplicate keyset sort property: " + item.column());
            }
          }
          keys.add(new KeysetSort(property, item.direction()));
        }
      }
      else if (position != null) {
        for (ScrollPosition.Entry entry : position.cursor()) {
          EntityProperty property = metadata.findProperty(entry.property());
          if (property == null) {
            throw new IllegalArgumentException("Unknown keyset sort property: " + entry.property());
          }
          for (KeysetSort key : keys) {
            if (key.property() == property) {
              throw new IllegalArgumentException("Duplicate keyset sort property: " + entry.property());
            }
          }
          keys.add(new KeysetSort(property, entry.direction()));
        }
      }
      EntityProperty idProperty = metadata.findIdProperty();
      if (idProperty != null && keys.stream().noneMatch(key -> key.property() == idProperty)) {
        keys.add(new KeysetSort(idProperty, keys.isEmpty() ? Order.ASC : keys.get(keys.size() - 1).direction()));
      }
      if (keys.isEmpty()) {
        throw new IllegalArgumentException("Keyset pagination requires an entity ID or explicit unique ordering");
      }
      return new KeysetOrder(List.copyOf(keys));
    }

    void validateCursor(List<ScrollPosition.Entry> cursor) {
      if (cursor.size() != keys.size()) {
        throw new IllegalArgumentException("Scroll position does not match the query ordering: cursor must contain every keyset sort property");
      }
      for (int i = 0; i < keys.size(); i++) {
        KeysetSort key = keys.get(i);
        ScrollPosition.Entry entry = cursor.get(i);
        if (!key.property().getName().equals(entry.property())) {
          throw new IllegalArgumentException("Scroll position does not match the query ordering: expected keyset property '%s' at index %d, but got '%s'"
                  .formatted(key.property().getName(), i, entry.property()));
        }
        if (key.direction() != entry.direction()) {
          throw new IllegalArgumentException("Scroll position does not match the query ordering: expected keyset direction '%s' for property '%s', but got '%s'"
                  .formatted(key.direction(), key.property().getName(), entry.direction()));
        }
      }
    }

    Restriction afterCursor() {
      KeysetSort last = keys.get(keys.size() - 1);
      Restriction comparison = after(last);
      for (int i = keys.size() - 2; i >= 0; i--) {
        KeysetSort key = keys.get(i);
        comparison = Restrictions.or(after(key), Restrictions.and(Restrictions.equal(key.property().getColumnName()), comparison));
      }
      return comparison;
    }

    private static Restriction after(KeysetSort key) {
      var column = key.property().getColumnName();
      return key.direction() == Order.ASC ? Restrictions.greaterThan(column) : Restrictions.lessThan(column);
    }

    void applyTo(SimpleSelect select) {
      for (KeysetSort key : keys) {
        select.orderBy().orderBy(key.property().getColumnName(), key.direction());
      }
    }

    void bindCursor(PreparedStatement statement, int index, List<ScrollPosition.Entry> cursor) throws SQLException {
      for (int i = 0; i < keys.size(); i++) {
        EntityProperty property = keys.get(i).property();
        Object value = cursor.get(i).value();
        property.setParameter(statement, index++, value);
        if (i < keys.size() - 1) {
          property.setParameter(statement, index++, value);
        }
      }
    }

    void validateRow(Object row) {
      for (KeysetSort key : keys) {
        if (key.property().getValue(row) == null) {
          throw new IllegalArgumentException("Keyset columns must not contain null values");
        }
      }
    }

    ScrollPosition positionFrom(Object row) {
      ArrayList<ScrollPosition.Entry> cursor = new ArrayList<>(keys.size());
      for (KeysetSort key : keys) {
        Object value = key.property().getValue(row);
        cursor.add(new ScrollPosition.Entry(key.property().getName(), value, key.direction()));
      }
      return ScrollPosition.keyset(cursor);
    }

  }

  private static final class ListScroll<T> implements Scroll<T> {

    private final List<T> rows;

    private final boolean last;

    private final KeysetOrder order;

    private ListScroll(List<T> rows, boolean last, KeysetOrder order) {
      this.rows = rows;
      this.last = last;
      this.order = order;
    }

    @Override
    public List<T> rows() {
      return rows;
    }

    @Override
    public ScrollPosition positionAt(int index) {
      return order.positionFrom(rows.get(index));
    }

    @Override
    public boolean isLast() {
      return last;
    }

  }

}
