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

package infra.session;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.io.Serializable;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * @author <a href="https://github.com/TAKETODAY">Harry Yang</a>
 * @since 1.0
 */
class PersistenceSessionRepositoryTests {

  @TempDir
  File tempDir;

//  static class

  static class User implements Serializable {
    public int age;
    public String name;

    public int getAge() {
      return age;
    }

    public void setAge(int age) {
      this.age = age;
    }

    public String getName() {
      return name;
    }

    public void setName(String name) {
      this.name = name;
    }

    @Override
    public boolean equals(Object o) {
      if (!(o instanceof User user))
        return false;
      return age == user.age && Objects.equals(name, user.name);
    }

    @Override
    public int hashCode() {
      return Objects.hash(age, name);
    }

  }

  @Test
  void expiredPersistedSessionIsDiscardedBeforeItCanBeRestored() throws Exception {
    var delegate = new InMemorySessionRepository(new SessionEventDispatcher(), () -> "id");
    var persister = mock(SessionPersister.class);
    var repository = new PersistenceSessionRepository(persister, delegate);
    Session expired = delegate.createSession("id");
    expired.setLastAccessTime(Instant.EPOCH);
    given(persister.findById("id")).willReturn(expired);

    assertThat(repository.retrieveSession("id")).isNull();
    assertThat(delegate.contains("id")).isFalse();
    verify(persister).remove("id");
  }

  @Test
  void administrativeLookupRestoresPersistedSessionWithoutRefreshingAccessTime() throws Exception {
    var delegate = new InMemorySessionRepository(new SessionEventDispatcher(), () -> "id");
    var persister = new FileSessionPersister(delegate);
    persister.setDirectory(tempDir);
    Session saved = delegate.createSession("id");
    delegate.saveOrUpdate(saved);
    Instant lastAccess = Instant.now().minusSeconds(60);
    saved.setLastAccessTime(lastAccess);
    saved.setAttribute("name", "value");
    persister.persist(saved);
    var restoredDelegate = new InMemorySessionRepository(new SessionEventDispatcher(), () -> "id");
    var restoredPersister = new FileSessionPersister(restoredDelegate);
    restoredPersister.setDirectory(tempDir);
    var repository = new PersistenceSessionRepository(restoredPersister, restoredDelegate);
    var manager = new DefaultSessionManager(repository, null);
    assertThat(manager.getSessionIds()).containsExactly("id");
    Session restored = manager.getSession("id");
    assertThat(restored).isNotNull();
    assertThat(restored.getLastAccessTime()).isEqualTo(lastAccess);
    assertThat(restored.getAttribute("name")).isEqualTo("value");
    assertThat(manager.getSession("id")).isSameAs(restored);
    assertThat(manager.invalidateSession("id")).isTrue();
    assertThat(manager.getSession("id")).isNull();
    assertThat(persister.contains("id")).isFalse();
  }

  @Test
  void registrationFailurePreservesThePersistedSessionForRetry() throws IOException {
    var source = new InMemorySessionRepository(new SessionEventDispatcher(), () -> "id");
    Session saved = source.createSession();
    source.saveOrUpdate(saved);
    saved.setAttribute("name", "value");
    var sourcePersister = new FileSessionPersister(source);
    sourcePersister.setDirectory(tempDir);
    sourcePersister.persist(saved);

    var delegate = new InMemorySessionRepository(new SessionEventDispatcher(), () -> "active");
    delegate.setMaxSessions(1);
    delegate.saveOrUpdate(delegate.createSession());
    var persister = new FileSessionPersister(delegate);
    persister.setDirectory(tempDir);
    var repository = new PersistenceSessionRepository(persister, delegate);

    assertThatThrownBy(() -> repository.findSession("id")).isInstanceOf(TooManyActiveSessionsException.class);
    assertThat(delegate.getIdentifiers()).containsExactly("active");
    assertThat(persister.contains("id")).isTrue();

    delegate.remove("active");

    Session restored = repository.findSession("id");
    assertThat(restored).isNotNull();
    assertThat(restored.getAttribute("name")).isEqualTo("value");
    assertThat(restored.getLastAccessTime()).isEqualTo(saved.getLastAccessTime());
    assertThat(delegate.findSession("id")).isSameAs(restored);
  }

  @Test
  void administrativeLookupDoesNotRestoreExpiredSession() throws Exception {
    var delegate = new InMemorySessionRepository(new SessionEventDispatcher(), () -> "id");
    var persister = new FileSessionPersister(delegate);
    persister.setDirectory(tempDir);
    Session saved = delegate.createSession("id");
    saved.setLastAccessTime(Instant.EPOCH);
    persister.persist(saved);

    var repository = new PersistenceSessionRepository(persister, delegate);
    assertThat(repository.findSession("id")).isNull();
    assertThat(repository.getIdentifiers()).isEmpty();
  }

  @Test
  void removeInvalidatesSessionThatExistsOnlyInPersistentStorage() throws Exception {
    var original = new InMemorySessionRepository(new SessionEventDispatcher(), () -> "id");
    var files = new FileSessionPersister(original);
    files.setDirectory(tempDir);
    Session saved = original.createSession("id");
    original.saveOrUpdate(saved);
    saved.setAttribute("name", "value");
    files.persist(saved);

    var delegate = new InMemorySessionRepository(new SessionEventDispatcher(), () -> "id");
    var persister = new FileSessionPersister(delegate);
    persister.setDirectory(tempDir);
    var repository = new PersistenceSessionRepository(persister, delegate);

    Session removed = repository.remove("id");
    assertThat(removed).isNotNull();
    assertThat(removed.isExpired()).isTrue();
    assertThat(removed.hasAttributes()).isFalse();
    assertThat(repository.getIdentifiers()).isEmpty();
    assertThat(repository.retrieveSession("id")).isNull();
    assertThat(repository.remove("id")).isNull();
  }

  @Test
  void failedPersistentRemovalStillReturnsAndEvictsTheInMemorySession() throws IOException {
    var delegate = new InMemorySessionRepository(new SessionEventDispatcher(), () -> "id");
    var persister = mock(SessionPersister.class);
    var repository = new PersistenceSessionRepository(persister, delegate);
    Session session = repository.createSession("id");
    repository.saveOrUpdate(session);
    willThrow(new IOException()).given(persister).remove("id");

    assertThat(repository.remove("id")).isSameAs(session);
    assertThat(session.isExpired()).isTrue();
    assertThat(delegate.contains("id")).isFalse();
    verify(persister).remove("id");
  }

  @Test
  void failedPersistentDeletionDoesNotRestoreTheRevokedSessionAndIsRetried() throws Exception {
    var dispatcher = new SessionEventDispatcher();
    var delegate = new InMemorySessionRepository(dispatcher, () -> "id");
    var persister = mock(SessionPersister.class);
    var repository = new PersistenceSessionRepository(persister, delegate);
    dispatcher.addSessionListeners(repository.createDestructionCallback());
    Session session = repository.createSession("id");
    repository.saveOrUpdate(session);
    given(persister.keys()).willReturn(new String[] { "id" });
    willThrow(new IOException("delete")).willThrow(new IllegalStateException("retry"))
            .willDoNothing().given(persister).remove("id");

    session.invalidate();

    assertThat(repository.getIdentifiers()).isEmpty();
    assertThat(repository.contains("id")).isFalse();
    assertThat(repository.retrieveSession("id")).isNull();
    assertThat(repository.findSession("id")).isNull();
    verify(persister, never()).findById("id");
    verify(persister, times(3)).remove("id");
  }

  @Test
  void destructionListenerCannotRestoreTheSessionBeingRemoved() throws Exception {
    var dispatcher = new SessionEventDispatcher();
    var delegate = new InMemorySessionRepository(dispatcher, () -> "id");
    var persister = mock(SessionPersister.class);
    var repository = new PersistenceSessionRepository(persister, delegate);
    var listener = mock(SessionListener.class);
    dispatcher.addSessionListeners(new SessionListener() {
      @Override
      public void sessionDestroyed(Session session) {
        listener.sessionDestroyed(repository.findSession(session.getId()));
      }
    });
    Session session = repository.createSession("id");
    repository.saveOrUpdate(session);

    assertThat(repository.remove("id")).isSameAs(session);

    verify(listener).sessionDestroyed(null);
    verify(persister, never()).findById("id");
    assertThat(delegate.contains("id")).isFalse();
  }

  @Test
  void removalAttemptsPersistentCleanupEvenWhenDelegateLookupFails() throws IOException {
    var delegate = mock(SessionRepository.class);
    var persister = mock(SessionPersister.class);
    var repository = new PersistenceSessionRepository(persister, delegate);
    var failure = new IllegalStateException("lookup");
    given(delegate.findSession("id")).willThrow(failure);
    willThrow(new IllegalStateException("delete")).given(persister).remove("id");

    assertThatThrownBy(() -> repository.remove("id")).isSameAs(failure);

    verify(persister).remove("id");
  }

  @Test
  void unreadableSessionIsKeptForRetryAfterTransientIoFailure() throws Exception {
    var delegate = new InMemorySessionRepository(new SessionEventDispatcher(), () -> "id");
    var persister = mock(SessionPersister.class);
    var repository = new PersistenceSessionRepository(persister, delegate);
    Session restored = delegate.createSession("id");
    given(persister.findById("id")).willThrow(new IOException()).willReturn(restored);

    assertThat(repository.retrieveSession("id")).isNull();
    verify(persister, never()).remove("id");
    assertThat(repository.retrieveSession("id")).isSameAs(restored);
  }

  @Test
  void incompatibleAndCorruptSessionsAreRemovedFromThePersister() throws Exception {
    var delegate = new InMemorySessionRepository(new SessionEventDispatcher(), () -> "id");
    var persister = mock(SessionPersister.class);
    var repository = new PersistenceSessionRepository(persister, delegate);
    given(persister.findById("incompatible")).willThrow(new ClassNotFoundException());
    given(persister.findById("corrupt")).willThrow(new ClassCastException());

    assertThat(repository.retrieveSession("incompatible")).isNull();
    verify(persister).remove("incompatible");
    assertThat(repository.retrieveSession("corrupt")).isNull();
    verify(persister).remove("corrupt");
  }

  @Test
  void shutdownContinuesPersistingOtherSessionsAfterWriteFailure() throws IOException {
    var delegate = mock(SessionRepository.class);
    var persister = mock(SessionPersister.class);
    var repository = new PersistenceSessionRepository(persister, delegate);
    Session first = new MapSession("first");
    Session last = new MapSession("last");
    given(delegate.getIdentifiers()).willReturn(new String[] { "first", "missing", "last" });
    given(delegate.findSession("first")).willReturn(first);
    given(delegate.findSession("last")).willReturn(last);
    willThrow(new IOException()).given(persister).persist(first);

    repository.destroy();

    verify(persister).persist(last);
    verify(persister, never()).persist(null);
  }

  @Test
  void lifecycle() throws IOException {
    var idGenerator = new SecureRandomSessionIdGenerator();
    var delegate = new InMemorySessionRepository(new SessionEventDispatcher(), idGenerator);
    var persister = new FileSessionPersister(delegate);
    persister.setDirectory(tempDir);

    var repository = new PersistenceSessionRepository(persister, delegate);

    String id = idGenerator.generateId();

    assertThat(repository.contains(id)).isFalse();
    assertThat(repository.getSessionCount()).isZero();
    assertThat(repository.getIdentifiers()).isEmpty();

    Session retrieveSession = repository.retrieveSession(id);
    assertThat(retrieveSession).isNull();

    Session session = repository.createSession(id);
    User loginUser = new User();
    loginUser.age = 20;
    loginUser.name = "TODAY";
    session.setAttribute("name", "value");
    session.setAttribute("loginUser", loginUser);
    persister.persist(session);

    assertThat(repository.getSessionCount()).isEqualTo(1);
    assertThat(repository.getIdentifiers()).contains(id);

    retrieveSession = repository.retrieveSession(id);
    assertThat(retrieveSession).isNotNull();
    assertThat(retrieveSession.getId()).isEqualTo(id);
    assertThat(retrieveSession.hasAttributes()).isTrue();
    assertThat(retrieveSession.getAttributeNames()).contains("name", "loginUser");
    assertThat(retrieveSession.getAttributes()).isNotNull()
        .contains(Map.entry("loginUser", loginUser), Map.entry("name", "value"));

    persister.clear();

    assertThat(repository.getSessionCount()).isEqualTo(1);
    assertThat(repository.getIdentifiers()).contains(id);
    retrieveSession = repository.retrieveSession(id);

    assertThat(retrieveSession).isNotNull();
    assertThat(retrieveSession.hasAttribute("name")).isTrue();
    assertThat(retrieveSession.hasAttribute("loginUser")).isTrue();
    assertThat(retrieveSession.hasAttribute("loginUser1")).isFalse();
    assertThat(retrieveSession.getAttribute("name")).isEqualTo("value");
    assertThat(retrieveSession.getAttribute("loginUser")).isEqualTo(loginUser);
    assertThat(retrieveSession).isSameAs(repository.retrieveSession(id));
    assertThat(retrieveSession.getCreationTime()).isEqualTo(session.getCreationTime());
    assertThat(retrieveSession.isExpired()).isEqualTo(session.isExpired());
    assertThat(session).isNotEqualTo(retrieveSession);

    assertThat(persister.keys()).isEmpty();

    // destroy

    repository.destroy();
    assertThat(repository.contains(id)).isTrue();
    assertThat(persister.keys()).hasSize(1).contains(id);
    assertThat(repository.getSessionCount()).isEqualTo(1);
    assertThat(repository.getIdentifiers()).contains(id);

    // removeSession

    repository.remove(retrieveSession);
    assertThat(persister.keys()).isEmpty();
    assertThat(repository.contains(id)).isFalse();
    assertThat(repository.getSessionCount()).isZero();
    assertThat(repository.getIdentifiers()).isEmpty();

  }

  @Test
  void constructor_ShouldThrowException_WhenSessionPersisterIsNull() {
    var delegate = new InMemorySessionRepository(new SessionEventDispatcher(), new SecureRandomSessionIdGenerator());

    assertThatThrownBy(() -> new PersistenceSessionRepository(null, delegate))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("SessionPersister is required");
  }

  @Test
  void constructor_ShouldThrowException_WhenDelegateIsNull() {
    var persister = new FileSessionPersister(new InMemorySessionRepository(new SessionEventDispatcher(), new SecureRandomSessionIdGenerator()));

    assertThatThrownBy(() -> new PersistenceSessionRepository(persister, null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("SessionRepository is required");
  }

  @Test
  void createSession_ShouldDelegateToUnderlyingRepository() {
    var idGenerator = new SecureRandomSessionIdGenerator();
    var delegate = new InMemorySessionRepository(new SessionEventDispatcher(), idGenerator);
    var persister = new FileSessionPersister(delegate);
    var repository = new PersistenceSessionRepository(persister, delegate);

    Session session = repository.createSession();

    assertThat(session).isNotNull();
    assertThat(session.getId()).isNotBlank();
  }

  @Test
  void createSessionWithId_ShouldDelegateToUnderlyingRepository() {
    var idGenerator = new SecureRandomSessionIdGenerator();
    var delegate = new InMemorySessionRepository(new SessionEventDispatcher(), idGenerator);
    var persister = new FileSessionPersister(delegate);
    var repository = new PersistenceSessionRepository(persister, delegate);

    String customId = "custom-session-id";
    Session session = repository.createSession(customId);

    assertThat(session).isNotNull();
    assertThat(session.getId()).isEqualTo(customId);
  }

  @Test
  void retrieveSession_ShouldReturnNull_WhenSessionNotFound() {
    var idGenerator = new SecureRandomSessionIdGenerator();
    var delegate = new InMemorySessionRepository(new SessionEventDispatcher(), idGenerator);
    var persister = new FileSessionPersister(delegate);
    var repository = new PersistenceSessionRepository(persister, delegate);

    Session session = repository.retrieveSession("non-existent-id");

    assertThat(session).isNull();
  }

  @Test
  void retrieveSession_ShouldReturnSessionFromDelegate_WhenAvailable() {
    var idGenerator = new SecureRandomSessionIdGenerator();
    var delegate = new InMemorySessionRepository(new SessionEventDispatcher(), idGenerator);
    var persister = new FileSessionPersister(delegate);
    var repository = new PersistenceSessionRepository(persister, delegate);

    String id = idGenerator.generateId();
    Session createdSession = repository.createSession(id);
    createdSession.setAttribute("key", "value");
    repository.saveOrUpdate(createdSession);

    Session retrievedSession = repository.retrieveSession(id);

    assertThat(retrievedSession).isNotNull();
    assertThat(retrievedSession.getId()).isEqualTo(id);
    assertThat(retrievedSession.getAttribute("key")).isEqualTo("value");
  }

  @Test
  void removeSessionByInstance_ShouldRemoveFromDelegateAndPersister() {
    var idGenerator = new SecureRandomSessionIdGenerator();
    var delegate = new InMemorySessionRepository(new SessionEventDispatcher(), idGenerator);
    var persister = new FileSessionPersister(delegate);
    var repository = new PersistenceSessionRepository(persister, delegate);

    String id = idGenerator.generateId();
    Session session = repository.createSession(id);
    session.setAttribute("key", "value");
    repository.saveOrUpdate(session);

    assertThat(repository.getSessionCount()).isEqualTo(1);

    repository.remove(session);

    assertThat(repository.getSessionCount()).isEqualTo(0);
    assertThat(repository.retrieveSession(id)).isNull();
  }

  @Test
  void removeSessionById_ShouldRemoveFromDelegateAndPersister() {
    var idGenerator = new SecureRandomSessionIdGenerator();
    var delegate = new InMemorySessionRepository(new SessionEventDispatcher(), idGenerator);
    var persister = new FileSessionPersister(delegate);
    var repository = new PersistenceSessionRepository(persister, delegate);

    String id = idGenerator.generateId();
    Session session = repository.createSession(id);
    session.setAttribute("key", "value");
    repository.saveOrUpdate(session);

    assertThat(repository.getSessionCount()).isEqualTo(1);

    Session removedSession = repository.remove(id);

    assertThat(removedSession).isNotNull();
    assertThat(repository.getSessionCount()).isEqualTo(0);
    assertThat(repository.retrieveSession(id)).isNull();
  }

  @Test
  void updateLastAccessTime_ShouldDelegateToUnderlyingRepository() {
    var idGenerator = new SecureRandomSessionIdGenerator();
    var delegate = new InMemorySessionRepository(new SessionEventDispatcher(), idGenerator);
    var persister = new FileSessionPersister(delegate);
    var repository = new PersistenceSessionRepository(persister, delegate);

    String id = idGenerator.generateId();
    Session session = repository.createSession(id);
    repository.saveOrUpdate(session);

    Instant beforeUpdate = session.getLastAccessTime();

    // Advance clock
    delegate.setClock(Clock.offset(delegate.getClock(), Duration.ofSeconds(10)));

    repository.updateLastAccessTime(session);

    assertThat(session.getLastAccessTime()).isAfter(beforeUpdate);
  }

  @Test
  void contains_ShouldReturnFalse_WhenSessionNotExists() {
    var idGenerator = new SecureRandomSessionIdGenerator();
    var delegate = new InMemorySessionRepository(new SessionEventDispatcher(), idGenerator);
    var persister = new FileSessionPersister(delegate);
    var repository = new PersistenceSessionRepository(persister, delegate);

    boolean result = repository.contains("non-existent-id");

    assertThat(result).isFalse();
  }

  @Test
  void getSessionCount_ShouldReturnZero_WhenNoSessions() {
    var idGenerator = new SecureRandomSessionIdGenerator();
    var delegate = new InMemorySessionRepository(new SessionEventDispatcher(), idGenerator);
    var persister = new FileSessionPersister(delegate);
    var repository = new PersistenceSessionRepository(persister, delegate);

    int count = repository.getSessionCount();

    assertThat(count).isEqualTo(0);
  }

  @Test
  void getIdentifiers_ShouldReturnEmptyArray_WhenNoSessions() {
    var idGenerator = new SecureRandomSessionIdGenerator();
    var delegate = new InMemorySessionRepository(new SessionEventDispatcher(), idGenerator);
    var persister = new FileSessionPersister(delegate);
    var repository = new PersistenceSessionRepository(persister, delegate);

    String[] identifiers = repository.getIdentifiers();

    assertThat(identifiers).isEmpty();
  }

  @Test
  void persistSessions_ShouldSaveAllDelegateSessions() throws IOException, ClassNotFoundException {
    var idGenerator = new SecureRandomSessionIdGenerator();
    var delegate = new InMemorySessionRepository(new SessionEventDispatcher(), idGenerator);
    var persister = new FileSessionPersister(delegate);
    persister.setDirectory(tempDir);
    var repository = new PersistenceSessionRepository(persister, delegate);

    String id1 = idGenerator.generateId();
    String id2 = idGenerator.generateId();

    Session session1 = repository.createSession(id1);
    session1.setAttribute("key1", "value1");
    repository.saveOrUpdate(session1);

    Session session2 = repository.createSession(id2);
    session2.setAttribute("key2", "value2");
    repository.saveOrUpdate(session2);

    repository.persistSessions();

    assertThat(persister.keys()).containsExactlyInAnyOrder(id1, id2);

    Session persistedSession1 = persister.findById(id1);
    Session persistedSession2 = persister.findById(id2);

    assertThat(persistedSession1).isNotNull();
    assertThat(persistedSession1.getAttribute("key1")).isEqualTo("value1");

    assertThat(persistedSession2).isNotNull();
    assertThat(persistedSession2.getAttribute("key2")).isEqualTo("value2");
  }

  @Test
  void shutdownPreservesLastAccessTimeInMemoryAndOnDisk() throws Exception {
    var idGenerator = new SecureRandomSessionIdGenerator();
    var delegate = new InMemorySessionRepository(new SessionEventDispatcher(), idGenerator);
    Instant now = Instant.parse("2026-01-01T00:00:00Z");
    delegate.setClock(Clock.fixed(now, ZoneOffset.UTC));
    var persister = new FileSessionPersister(delegate);
    persister.setDirectory(tempDir);
    var repository = new PersistenceSessionRepository(persister, delegate);

    String id = idGenerator.generateId();
    Session session = repository.createSession(id);
    Instant lastAccess = now.minusSeconds(60);
    session.setLastAccessTime(lastAccess);
    repository.saveOrUpdate(session);

    repository.destroy();

    assertThat(persister.keys()).containsExactly(id);
    assertThat(session.getLastAccessTime()).isEqualTo(lastAccess);
    assertThat(session.isNew()).isTrue();
    Session persisted = persister.findById(id);
    assertThat(persisted).isNotNull();
    assertThat(persisted.getLastAccessTime()).isEqualTo(lastAccess);
  }

  @Test
  void persisterDestructionCallback_SessionDestroyed_ShouldRemoveFromPersister() throws IOException {
    var idGenerator = new SecureRandomSessionIdGenerator();
    var delegate = new InMemorySessionRepository(new SessionEventDispatcher(), idGenerator);
    var persister = new FileSessionPersister(delegate);
    persister.setDirectory(tempDir);
    var callback = new PersistenceSessionRepository(persister, delegate).createDestructionCallback();

    String id = idGenerator.generateId();
    Session session = delegate.createSession(id);
    session.setAttribute("key", "value");
    persister.persist(session);

    assertThat(persister.keys()).contains(id);

    callback.sessionDestroyed(session);

    assertThat(persister.keys()).doesNotContain(id);
  }

}
