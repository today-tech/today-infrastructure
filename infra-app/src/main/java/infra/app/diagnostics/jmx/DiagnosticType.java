/*
 * Copyright 2017 - 2026 the TODAY authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package infra.app.diagnostics.jmx;

import java.util.List;
import java.util.Set;

import infra.context.properties.bind.Bindable;
import infra.context.properties.bind.Binder;
import infra.core.env.ConfigurableEnvironment;

/**
 * Diagnostics that can be enabled on the application's read-only diagnostic MXBeans via
 * {@code app.console.diagnostics}.
 *
 * @author <a href="https://github.com/TAKETODAY">海子 Yang</a>
 * @since 1.0
 */
public enum DiagnosticType {

  /** Registered bean names, types, scopes, sources and dependencies. */
  BEANS,

  /** Recorded startup condition outcomes and messages. */
  CONDITIONS,

  /** Property source precedence, origins and profiles. */
  ENVIRONMENT,

  /** Registered MVC handler methods and their request conditions. */
  MAPPINGS,

  /** Startup timings and buffered steps. */
  STARTUP,

  /** Registered schedules and their most recent execution outcomes. */
  SCHEDULED_TASKS;

  static Set<DiagnosticType> enabledIn(ConfigurableEnvironment environment) {
    return Set.copyOf(Binder.get(environment).bind("app.console.diagnostics", Bindable.listOf(DiagnosticType.class))
            .orElseGet(List::of));
  }
}
