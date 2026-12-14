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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.SQLTimeoutException;

import javax.sql.DataSource;

import infra.dao.CannotAcquireLockException;
import infra.dao.InvalidDataAccessApiUsageException;
import infra.dao.QueryTimeoutException;
import infra.jdbc.RepositoryManager;
import infra.jdbc.core.JdbcTemplate;
import infra.jdbc.datasource.DriverManagerDataSource;
import infra.jdbc.datasource.TransactionAwareDataSourceProxy;
import infra.jdbc.format.SqlStatementLogger;
import infra.persistence.DefaultEntityMetadataFactory;
import infra.persistence.EntityManager;
import infra.persistence.EntityMetadata;
import infra.persistence.LockMode;
import infra.persistence.LockOptions;
import infra.persistence.LockOptionsSource;
import infra.persistence.LockWait;
import infra.persistence.annotation.EntityRef;
import infra.persistence.annotation.Id;
import infra.persistence.annotation.Table;
import infra.persistence.annotation.Transient;
import infra.persistence.platform.Platform;
import infra.persistence.query.FindByIdQuery;
import infra.persistence.query.QueryStatement;
import infra.persistence.query.QueryStatement.RenderContext;
import infra.persistence.query.SimpleSelectQueryStatement;
import infra.persistence.query.StatementSequence;
import infra.persistence.sql.OrderSpec;
import infra.persistence.sql.OrderSpecSource;
import infra.persistence.sql.SimpleSelect;
import infra.transaction.TransactionDefinition;
import infra.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.intThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;

class EntityLockingTests {

  private static final LockOptions UPDATE_NOWAIT = new LockOptions(LockMode.UPDATE, LockWait.NOWAIT);

  private static final LockOptions UPDATE_SKIP_LOCKED = new LockOptions(LockMode.UPDATE, LockWait.SKIP_LOCKED);

  @Test
  void lockingReadRejectsMissingReadOnlyAndUnrelatedTransactions() {
    var db = new DriverManagerDataSource("jdbc:h2:mem:locking-guard", "sa", "");
    var repository = new RepositoryManager(db);
    EntityManager entities = new DefaultEntityManager(repository);
    Runnable read = () -> entities.findFirst(Job.class, new LockingIdQuery(1, LockOptions.FOR_UPDATE));

    assertThatThrownBy(read::run).isInstanceOf(InvalidDataAccessApiUsageException.class);
    assertThatThrownBy(() -> entities.find(Job.class, new ReadyJobs(LockOptions.FOR_UPDATE)))
            .isInstanceOf(InvalidDataAccessApiUsageException.class);
    new TransactionTemplate(repository.getTransactionManager(), TransactionDefinition.forReadOnly())
            .executeWithoutResult(status -> assertThatThrownBy(read::run).isInstanceOf(InvalidDataAccessApiUsageException.class));

    var other = new RepositoryManager("jdbc:h2:mem:other-data-source", "sa", "");
    new TransactionTemplate(other.getTransactionManager()).executeWithoutResult(status -> {
      // Even after this DataSource has a connection bound for synchronization,
      // it does not participate in the other DataSource's JDBC transaction.
      new JdbcTemplate(db).queryForObject("SELECT 1", Integer.class);
      assertThatThrownBy(read::run).isInstanceOf(InvalidDataAccessApiUsageException.class);
    });
  }

  @Test
  void lockingFirstAcceptsCustomStatementSequence() {
    var db = new DriverManagerDataSource("jdbc:h2:mem:locking-custom-statement", "sa", "");
    var repository = new RepositoryManager(db);
    EntityManager entities = new DefaultEntityManager(repository, Platform.mysql());
    QueryStatement query = new ReadyJobs(LockOptions.FOR_UPDATE) {
      @Override
      public StatementSequence render(RenderContext context) {
        return new CustomLockingSelect(context.lockOptions(), context.limitToFirst() ? 1 : null);
      }
    };

    assertThatThrownBy(() -> entities.findFirst(Job.class, query))
            .isInstanceOf(InvalidDataAccessApiUsageException.class).hasMessageContaining("active read-write JDBC transaction");

    new TransactionTemplate(repository.getTransactionManager()).executeWithoutResult(status -> {
      var jdbc = new JdbcTemplate(db);
      jdbc.execute("CREATE TABLE infra_lock_test_job (id INT PRIMARY KEY, job_state INT NOT NULL)");
      jdbc.update("INSERT INTO infra_lock_test_job (id, job_state) VALUES (1, 0), (2, 1), (3, 1)");

      assertThat(entities.findFirst(Job.class, query)).extracting(job -> job.id).isEqualTo(2);
      assertThat(entities.find(Job.class, query)).extracting(job -> job.id).containsExactly(2, 3);
    });
  }

  @Test
  void lockingReadAppliesTheRemainingTransactionTimeoutBeforeExecution() throws SQLException {
    DataSource dataSource = mock(DataSource.class);
    Connection connection = mock(Connection.class);
    PreparedStatement statement = mock(PreparedStatement.class);
    var failure = new SQLTimeoutException("Query timed out while waiting for a row lock");
    given(dataSource.getConnection()).willReturn(connection);
    given(connection.prepareStatement(anyString())).willReturn(statement);
    given(statement.executeQuery()).willThrow(failure);

    var repository = new RepositoryManager(dataSource);
    EntityManager entities = new DefaultEntityManager(repository, Platform.mysql());
    var transaction = new TransactionTemplate(repository.getTransactionManager());
    int timeoutSeconds = 30;
    transaction.setTimeout(timeoutSeconds);

    assertThatThrownBy(() -> transaction.executeWithoutResult(status ->
            entities.findFirst(Job.class, new LockingIdQuery(1, LockOptions.FOR_UPDATE))))
            .isInstanceOf(QueryTimeoutException.class).hasCause(failure);

    var order = inOrder(statement);
    order.verify(statement).setQueryTimeout(intThat(seconds -> seconds > 0 && seconds <= timeoutSeconds));
    order.verify(statement).executeQuery();
    order.verify(statement).close();
  }

  @Test
  void renderAppliesLockAndCapsOnlyLockingFirstRowQueries() {
    var metadata = new DefaultEntityMetadataFactory().getEntityMetadata(Job.class);
    var query = new ReadyJobs(null) {
      @Override
      protected void renderInternal(RenderContext context, SimpleSelect select) {
        super.renderInternal(context, select);
        select.limit(5).offset(2);
      }
    };
    Platform platform = Platform.mysql();

    assertThat(query.render(new RenderContext(metadata, UPDATE_NOWAIT, true)).toStatementString(platform))
            .endsWith(" LIMIT 1 OFFSET 2 for update nowait");
    assertThat(query.render(new RenderContext(metadata, UPDATE_NOWAIT, false)).toStatementString(platform))
            .endsWith(" LIMIT 5 OFFSET 2 for update nowait");
    assertThat(query.render(new RenderContext(metadata, null, true)).toStatementString(platform))
            .endsWith(" LIMIT 5 OFFSET 2");
  }

  @Test
  void lockingReadRejectsUnsupportedDatabaseBeforeExecutingSelect() {
    var db = new DriverManagerDataSource("jdbc:h2:mem:locking-unsupported", "sa", "");
    var repository = new RepositoryManager(db);
    EntityManager entities = new DefaultEntityManager(repository);
    new TransactionTemplate(repository.getTransactionManager()).executeWithoutResult(status ->
            assertThatThrownBy(() -> entities.findFirst(Job.class, new LockingIdQuery(1, LockOptions.FOR_UPDATE)))
                    .isInstanceOf(UnsupportedOperationException.class).hasMessageContaining("GenericPlatform"));
  }

  @Test
  void lookupByIdCannotConfuseLockedRowWithMissingRow() {
    EntityManager entities = new DefaultEntityManager(new RepositoryManager("jdbc:h2:mem:locking-id", "sa", ""));
    assertThatIllegalArgumentException().isThrownBy(() -> entities.findFirst(Job.class, new LockingIdQuery(1, UPDATE_SKIP_LOCKED)))
            .withMessageContaining("SKIP_LOCKED");
  }

  @Test
  void exampleLockOptionsAreUsedOnlyForEntityRetrieval() {
    var db = new DriverManagerDataSource("jdbc:h2:mem:locking-example", "sa", "");
    var repository = new RepositoryManager(db);
    EntityManager entities = new DefaultEntityManager(repository);
    new TransactionTemplate(repository.getTransactionManager()).executeWithoutResult(status -> {
      var jdbc = new JdbcTemplate(db);
      jdbc.execute("CREATE TABLE infra_lock_test_job (id INT PRIMARY KEY, job_state INT NOT NULL)");
      jdbc.update("INSERT INTO infra_lock_test_job (id, job_state) VALUES (1, 0), (2, 1)");
      assertThat(entities.count(Job.class, new ReadyJobsExample(UPDATE_NOWAIT)).intValue()).isEqualTo(1);
      assertThat(entities.findFirst(Job.class, new ReadyJobsExample(null))).extracting(job -> job.id).isEqualTo(2);
      assertThat(entities.findFirst(Job.class, new ReadyJobs(null))).extracting(job -> job.id).isEqualTo(2);
    });

    var lockedExample = new ReadyJobsExample(UPDATE_NOWAIT);
    assertThatThrownBy(() -> entities.findFirst(Job.class, lockedExample)).isInstanceOf(InvalidDataAccessApiUsageException.class);
    assertThatThrownBy(() -> entities.find(Job.class, lockedExample)).isInstanceOf(InvalidDataAccessApiUsageException.class);
  }

  @Test
  @EnabledIfEnvironmentVariable(named = "INFRA_LOCK_POSTGRES_URL", matches = ".+")
  void postgresLockingReadsKeepLocksUntilTransactionCompletion() {
    verifyLockingReads("INFRA_LOCK_POSTGRES", "");
  }

  @Test
  @EnabledIfEnvironmentVariable(named = "INFRA_LOCK_MYSQL_URL", matches = ".+")
  void mysqlLockingReadsKeepLocksUntilTransactionCompletion() {
    verifyLockingReads("INFRA_LOCK_MYSQL", " ENGINE=InnoDB");
  }

  // Point the environment variables at a dedicated test database where the named table does not exist.
  private void verifyLockingReads(String prefix, String tableOptions) {
    var dataSource = new DriverManagerDataSource(System.getenv(prefix + "_URL"),
            System.getenv(prefix + "_USER"), System.getenv(prefix + "_PASSWORD"));
    var jdbc = new JdbcTemplate(dataSource);
    jdbc.execute("CREATE TABLE infra_lock_test_job (id INT PRIMARY KEY, job_state INT NOT NULL)" + tableOptions);
    try {
      jdbc.update("INSERT INTO infra_lock_test_job (id, job_state) VALUES (1, 0), (2, 1), (3, 1)");
      // Exercise a transaction-aware DataSource as well as auto-detection on a default manager.
      var repository = new RepositoryManager(new TransactionAwareDataSourceProxy(dataSource));
      var entities = new DefaultEntityManager(repository);
      var logger = mock(SqlStatementLogger.class);
      given(logger.isTraceEnabled()).willReturn(true);
      entities.setStatementLogger(logger);
      var outer = new TransactionTemplate(repository.getTransactionManager());
      outer.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
      var competitor = new TransactionTemplate(repository.getTransactionManager());
      competitor.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
      competitor.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);

      outer.executeWithoutResult(status -> {
        assertThat(entities.findFirst(Job.class, new LockingIdQuery(99, LockOptions.FOR_UPDATE))).isNull();
        assertThat(entities.findFirst(Job.class, new ReadyJobsExample(LockOptions.FOR_UPDATE))).extracting(job -> job.id).isEqualTo(2);
        assertThatThrownBy(() -> competitor.executeWithoutResult(other ->
                entities.findFirst(Job.class, new LockingIdQuery(2, UPDATE_NOWAIT))))
                .isInstanceOf(CannotAcquireLockException.class);
        competitor.executeWithoutResult(other -> assertThat(entities.findFirst(Job.class, new ReadyJobs(UPDATE_SKIP_LOCKED)))
                .extracting(job -> job.id).isEqualTo(3));
      });

      outer.executeWithoutResult(status -> {
        assertThat(entities.findFirst(Job.class, new ReadyJobs(UPDATE_SKIP_LOCKED) {
          @Override
          protected void renderInternal(RenderContext context, SimpleSelect select) {
            super.renderInternal(context, select);
            select.limit(0);
          }
        })).isNull();
        status.setRollbackOnly();
      });

      var share = new LockOptions(LockMode.SHARE, LockWait.NOWAIT);
      outer.executeWithoutResult(status -> {
        assertThat(entities.findFirst(Job.class, new LockingIdQuery(2, share))).extracting(job -> job.id).isEqualTo(2);
        competitor.executeWithoutResult(other -> assertThat(entities.findFirst(Job.class, new LockingIdQuery(2, share))).isNotNull());
        assertThatThrownBy(() -> competitor.executeWithoutResult(other ->
                entities.findFirst(Job.class, new LockingIdQuery(2, UPDATE_NOWAIT))))
                .isInstanceOf(CannotAcquireLockException.class);
      });

      outer.executeWithoutResult(status -> {
        assertThat(entities.find(Job.class, new ReadyJobsExample(LockOptions.FOR_UPDATE)))
                .extracting(job -> job.id).containsExactly(2, 3);
        competitor.executeWithoutResult(other -> assertThat(entities.findFirst(Job.class, new ReadyJobs(UPDATE_SKIP_LOCKED)))
                .isNull());
      });
    }
    finally {
      jdbc.execute("DROP TABLE infra_lock_test_job");
    }
  }

  @Table("infra_lock_test_job")
  public static class Job {

    @Id
    public int id;

    public int jobState;

  }

  @EntityRef(Job.class)
  public static class ReadyJobsExample implements LockOptionsSource, OrderSpecSource {

    public final int jobState = 1;

    @Transient
    public final @Nullable LockOptions options;

    ReadyJobsExample(@Nullable LockOptions options) {
      this.options = options;
    }

    @Override
    public @Nullable LockOptions lockOptions() {
      return options;
    }

    @Override
    public OrderSpec orderSpec() {
      return OrderSpec.asc("id");
    }

  }

  private static class LockingIdQuery extends FindByIdQuery implements LockOptionsSource {

    private final LockOptions options;

    LockingIdQuery(int id, LockOptions options) {
      super(id);
      this.options = options;
    }

    @Override
    public LockOptions lockOptions() {
      return options;
    }

  }

  private record CustomLockingSelect(@Nullable LockOptions lockOptions, @Nullable Integer limit)
          implements StatementSequence {

    @Override
    public String toStatementString(Platform platform) {
      var sql = new StringBuilder("SELECT id, job_state FROM infra_lock_test_job WHERE job_state = ? ORDER BY id");
      platform.appendPagination(sql, limit, null);
      if (lockOptions != null) {
        sql.append(platform.getLockingReadClause(lockOptions));
      }
      return sql.toString();
    }

  }

  private static class ReadyJobs extends SimpleSelectQueryStatement implements LockOptionsSource {

    private final @Nullable LockOptions options;

    ReadyJobs(@Nullable LockOptions options) {
      this.options = options;
    }

    @Override
    public @Nullable LockOptions lockOptions() {
      return options;
    }

    @Override
    protected void renderInternal(RenderContext context, SimpleSelect select) {
      select.addRestriction("job_state").orderBy().asc(context.metadata().idProperty().getColumnName());
    }

    @Override
    public int setParameter(EntityMetadata metadata, PreparedStatement statement, int parameterIndex) throws SQLException {
      statement.setInt(parameterIndex, 1);
      return parameterIndex + 1;
    }

  }

}
