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

import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.config.DefaultConfiguration;
import org.apache.logging.log4j.core.impl.Log4jLogEvent;
import org.apache.logging.log4j.core.pattern.LogEventPatternConverter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests for {@link WhitespaceThrowablePatternConverter}.
 *
 * @author Vladimir Tsanev
 */
class WhitespaceThrowablePatternConverterTests {

  private final LogEventPatternConverter converter = WhitespaceThrowablePatternConverter
          .newInstance(new DefaultConfiguration(), new String[] {});

  @Test
  void noStackTrace() {
    LogEvent event = Log4jLogEvent.newBuilder().build();
    StringBuilder builder = new StringBuilder();
    this.converter.format(event, builder);
    assertThat(builder).isEmpty();
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = "short")
  void withStackTrace(String option) {
    String[] options = option == null ? null : (option.isEmpty() ? new String[0] : new String[] { option });
    var converter = WhitespaceThrowablePatternConverter.newInstance(new DefaultConfiguration(), options);
    LogEvent event = Log4jLogEvent.newBuilder().setThrown(new Exception("test failure")).build();
    StringBuilder builder = new StringBuilder();
    converter.format(event, builder);
    assertThat(builder.toString()).startsWith(System.lineSeparator()).contains("test failure")
            .endsWith(System.lineSeparator());
  }

}
