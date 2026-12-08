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

package infra.app.diagnostics.jmx;

import infra.app.context.metrics.buffering.BufferingApplicationStartup;
import infra.context.ApplicationContextInitializer;
import infra.context.ConfigurableApplicationContext;
import infra.core.Ordered;
import infra.core.metrics.ApplicationStartup;

/**
 * Installs a bounded startup recorder before refresh when startup diagnostics are enabled.
 *
 * @author <a href="https://github.com/TAKETODAY">海子 Yang</a>
 * @since 1.0
 */
public final class StartupDiagnosticsInitializer implements ApplicationContextInitializer, Ordered {

  private static final int CAPACITY = 2048;

  @Override
  public int getOrder() {
    return LOWEST_PRECEDENCE;
  }

  @Override
  public void initialize(ConfigurableApplicationContext context) {
    var environment = context.getEnvironment();
    if (context.getApplicationStartup() == ApplicationStartup.DEFAULT
            && environment.getFlag("app.console.enabled", false)
            && DiagnosticType.enabledIn(environment).contains(DiagnosticType.STARTUP)) {
      context.setApplicationStartup(new BufferingApplicationStartup(CAPACITY));
    }
  }
}
