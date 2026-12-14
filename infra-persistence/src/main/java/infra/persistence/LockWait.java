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

/**
 * Behavior when a selected row cannot be locked immediately.
 * These options do not control waits for other resources, such as table locks.
 *
 * @author <a href="https://github.com/TAKETODAY">海子 Yang</a>
 * @since 1.0
 */
public enum LockWait {

  /** Use the database's default lock wait behavior, including any configured timeout. */
  DEFAULT,

  /** Fail if a conflicting row lock prevents immediate acquisition. */
  NOWAIT,

  /** Omit rows that cannot be locked immediately. */
  SKIP_LOCKED

}
