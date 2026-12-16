/*
 * Copyright 2012-present the original author or authors.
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

// Modifications Copyright 2017 - 2026 the TODAY authors.

package infra.app.logging.log4j2;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.lookup.Interpolator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import infra.test.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

/**
 * Tests for {@link InfraEnvironmentLookup}.
 *
 * @author Phillip Webb
 */
class InfraEnvironmentLookupTests {

  private MockEnvironment environment;

  private LoggerContext loggerContext;

  @BeforeEach
  void setup() {
    this.environment = new MockEnvironment();
    this.loggerContext = (LoggerContext) LogManager.getContext(false);
    this.loggerContext.putObject(Log4J2LoggingSystem.ENVIRONMENT_KEY, this.environment);
  }

  @AfterEach
  void cleanup() {
    this.loggerContext.removeObject(Log4J2LoggingSystem.ENVIRONMENT_KEY);
  }

  @Test
  void lookupWhenFoundInEnvironmentReturnsValue() {
    this.environment.setProperty("test", "test");
    Interpolator lookup = createLookup(this.loggerContext);
    assertThat(lookup.lookup("infra:test")).isEqualTo("test");
  }

  @Test
  void lookupWhenNotFoundInEnvironmentReturnsNull() {
    Interpolator lookup = createLookup(this.loggerContext);
    assertThat(lookup.lookup("infra:test")).isNull();
  }

  @Test
  void lookupWhenNoInfraEnvironmentThrowsException() {
    this.loggerContext.removeObject(Log4J2LoggingSystem.ENVIRONMENT_KEY);
    Interpolator lookup = createLookup(this.loggerContext);
    assertThatIllegalStateException().isThrownBy(() -> lookup.lookup("infra:test"))
            .withMessage("Unable to obtain Infra Environment from LoggerContext. "
                    + "This can happen if your log4j2 configuration filename does not end with '-infra' "
                    + "(for example using 'log4j2.xml' instead of 'log4j2-infra.xml')");
  }

  private Interpolator createLookup(LoggerContext context) {
    Interpolator lookup = new Interpolator();
    lookup.setConfiguration(context.getConfiguration());
    lookup.setLoggerContext(context);
    return lookup;
  }

}
