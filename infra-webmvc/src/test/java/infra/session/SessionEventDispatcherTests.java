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
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * @author <a href="https://github.com/TAKETODAY">海子 Yang</a>
 * @since 1.0
 */
@ExtendWith(MockitoExtension.class)
class SessionEventDispatcherTests {

  @Mock
  Session session;

  @Mock
  SessionListener listener;

  SessionEventDispatcher dispatcher = new SessionEventDispatcher();

  @Test
  void shouldNotifyListenersSessionCreated() {
    dispatcher.addSessionListeners(new SessionListener() { });
    dispatcher.addSessionListeners(listener);
    dispatcher.sessionCreated(session);

    verify(listener).sessionCreated(session);
  }

  @Test
  void sessionIdChangeNotifiesListenersWithPreviousId() {
    dispatcher.addSessionListeners(new SessionListener() { }, listener);
    var repository = new InMemorySessionRepository(dispatcher, () -> "replacement");
    Session original = repository.createSession("original");
    repository.saveOrUpdate(original);

    assertThat(original.changeSessionId()).isEqualTo("replacement");
    verify(listener).sessionIdChanged(original, "original");
  }

  @Test
  void creationAndIdChangeContinueAfterListenerFailure() {
    var failingListener = mock(SessionListener.class);
    dispatcher.addSessionListeners(failingListener, listener);
    var repository = new InMemorySessionRepository(dispatcher, () -> "replacement");
    Session stored = repository.createSession("original");
    willThrow(new IllegalStateException("create")).given(failingListener).sessionCreated(stored);
    willThrow(new IllegalStateException("change ID")).given(failingListener).sessionIdChanged(stored, "original");

    repository.saveOrUpdate(stored);
    assertThat(repository.findSession("original")).isSameAs(stored);
    assertThat(stored.changeSessionId()).isEqualTo("replacement");
    assertThat(repository.findSession("original")).isNull();
    assertThat(repository.findSession("replacement")).isSameAs(stored);
    verify(listener).sessionCreated(stored);
    verify(listener).sessionIdChanged(stored, "original");
  }

  @Test
  void shouldNotifyListenersSessionDestroyed() {
    dispatcher.addSessionListeners(new SessionListener() { });
    dispatcher.addSessionListeners(listener);
    dispatcher.sessionDestroyed(session);

    verify(listener).sessionDestroyed(session);
  }

  @Mock
  SessionAttributeListener attributeListener;

  @Test
  void invalidationContinuesAfterDestructionAndAttributeCallbacksFail() {
    var failingListener = mock(SessionListener.class);
    var failingAttributeListener = mock(SessionAttributeListener.class);
    var failingBinding = mock(AttributeBindingListener.class);
    var otherBinding = mock(AttributeBindingListener.class);
    dispatcher.addSessionListeners(failingListener, listener);
    dispatcher.addAttributeListeners(failingAttributeListener, attributeListener);
    var repository = new InMemorySessionRepository(dispatcher, () -> "id");
    Session stored = repository.createSession();
    repository.saveOrUpdate(stored);
    stored.setAttribute("failing", failingBinding);
    stored.setAttribute("other", otherBinding);
    willThrow(new IllegalStateException("destroy")).given(failingListener).sessionDestroyed(stored);
    willThrow(new IllegalStateException("unbind")).given(failingBinding).valueUnbound(stored, "failing");
    willThrow(new IllegalStateException("remove")).given(failingAttributeListener)
            .attributeRemoved(stored, "failing", failingBinding);

    stored.invalidate();
    stored.invalidate();

    assertThat(stored.isExpired()).isTrue();
    assertThat(stored.hasAttributes()).isFalse();
    assertThat(repository.contains("id")).isFalse();
    verify(listener, times(1)).sessionDestroyed(stored);
    verify(otherBinding).valueUnbound(stored, "other");
    verify(attributeListener).attributeRemoved(stored, "failing", failingBinding);
    verify(attributeListener).attributeRemoved(stored, "other", otherBinding);
  }

  @Test
  void shouldNotifyAttributeListenersOnAttributeAdded() {
    dispatcher.addAttributeListeners(attributeListener);
    String name = "name";
    Object value = "value";

    dispatcher.attributeAdded(session, name, value);

    verify(attributeListener).attributeAdded(session, name, value);
  }

  @Test
  void shouldNotifyAttributeListenersOnAttributeRemoved() {
    dispatcher.addAttributeListeners(attributeListener);
    String name = "name";
    Object value = "value";

    dispatcher.attributeRemoved(session, name, value);

    verify(attributeListener).attributeRemoved(session, name, value);
  }

  @Test
  void shouldNotifyAttributeListenersOnAttributeReplaced() {
    dispatcher.addAttributeListeners(attributeListener);
    String name = "name";
    Object oldValue = "oldValue";
    Object newValue = "newValue";

    dispatcher.attributeReplaced(session, name, oldValue, newValue);

    verify(attributeListener).attributeReplaced(session, name, oldValue, newValue);
  }

  @Test
  void attributeAdditionAndReplacementContinueAfterListenerFailure() {
    var failingListener = mock(SessionAttributeListener.class);
    dispatcher.addAttributeListeners(failingListener, attributeListener);
    Session stored = new MapSession("id", dispatcher);
    willThrow(new IllegalStateException("add")).given(failingListener).attributeAdded(stored, "name", "old");
    willThrow(new IllegalStateException("replace")).given(failingListener)
            .attributeReplaced(stored, "name", "old", "new");

    stored.setAttribute("name", "old");
    stored.setAttribute("name", "new");

    assertThat(stored.getAttribute("name")).isEqualTo("new");
    verify(attributeListener).attributeAdded(stored, "name", "old");
    verify(attributeListener).attributeReplaced(stored, "name", "old", "new");
  }

  @Test
  void shouldHandleMultipleSessionListeners() {
    SessionListener listener2 = mock(SessionListener.class);
    dispatcher.addSessionListeners(listener, listener2);

    dispatcher.sessionCreated(session);

    verify(listener).sessionCreated(session);
    verify(listener2).sessionCreated(session);
  }

  @Test
  void shouldHandleMultipleAttributeListeners() {
    SessionAttributeListener attributeListener2 = mock(SessionAttributeListener.class);
    dispatcher.addAttributeListeners(attributeListener, attributeListener2);
    String name = "name";
    Object value = "value";

    dispatcher.attributeAdded(session, name, value);

    verify(attributeListener).attributeAdded(session, name, value);
    verify(attributeListener2).attributeAdded(session, name, value);
  }

  @Test
  void shouldAddSessionListenersFromCollection() {
    dispatcher.addSessionListeners(List.of(listener));
    dispatcher.sessionCreated(session);

    verify(listener).sessionCreated(session);
  }

  @Test
  void shouldAddAttributeListenersFromCollection() {
    dispatcher.addAttributeListeners(List.of(attributeListener));
    String name = "name";
    Object value = "value";

    dispatcher.attributeAdded(session, name, value);

    verify(attributeListener).attributeAdded(session, name, value);
  }

  @Test
  void shouldNotThrowExceptionWhenNoListenersArePresent() {
    dispatcher.sessionCreated(session);
    dispatcher.sessionDestroyed(session);
    dispatcher.attributeAdded(session, "name", "value");
    dispatcher.attributeRemoved(session, "name", "value");
    dispatcher.attributeReplaced(session, "name", "old", "new");
  }

  @Test
  void shouldDoNothingWhenSessionListenerListIsEmpty() {
    dispatcher.sessionCreated(session);
    dispatcher.sessionDestroyed(session);
    // No exception should be thrown, and no interactions should occur if there were mocks.
  }

  @Test
  void shouldDoNothingWhenAttributeListenerListIsEmpty() {
    dispatcher.attributeAdded(session, "name", "value");
    dispatcher.attributeRemoved(session, "name", "value");
    dispatcher.attributeReplaced(session, "name", "old", "new");
    // No exception should be thrown.
  }

  @Test
  void shouldNotAddAnyListenersWhenAddingEmptySessionListenerArray() {
    dispatcher.addSessionListeners(listener);
    dispatcher.addSessionListeners(); // Add empty array

    assertThat(dispatcher.getSessionListeners()).containsExactly(listener);
  }

  @Test
  void shouldNotAddAnyListenersWhenAddingEmptyAttributeListenerArray() {
    dispatcher.addAttributeListeners(attributeListener);
    dispatcher.addAttributeListeners(); // Add empty array

    assertThat(dispatcher.getAttributeListeners()).containsExactly(attributeListener);
  }

  @Test
  void shouldNotAddAnyListenersWhenAddingEmptySessionListenerCollection() {
    dispatcher.addSessionListeners(listener);
    dispatcher.addSessionListeners(Collections.emptyList());

    assertThat(dispatcher.getSessionListeners()).containsExactly(listener);
  }

  @Test
  void shouldNotAddAnyListenersWhenAddingEmptyAttributeListenerCollection() {
    dispatcher.addAttributeListeners(attributeListener);
    dispatcher.addAttributeListeners(Collections.emptyList());

    assertThat(dispatcher.getAttributeListeners()).containsExactly(attributeListener);
  }

}
