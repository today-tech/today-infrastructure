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

package infra.app.logging;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.util.Objects;

import infra.util.ClassUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests for {@link StandardStackTracePrinter}.
 *
 * @author Phillip Webb
 * @author Raunak Kumar Pandey
 */
class StandardStackTracePrinterTests {

  @Test
  void printStackTraceToStringWrapsIOException() {
    var failure = new IOException("Cannot print stack trace");
    StackTracePrinter printer = (throwable, out) -> {
      throw failure;
    };

    assertThatThrownBy(() -> printer.printStackTraceToString(new IllegalStateException()))
            .isInstanceOf(UncheckedIOException.class)
            .hasCause(failure);
  }

  @Test
  void rootLastPrintsStackTrace() {
    Throwable exception = TestException.create();
    StandardStackTracePrinter printer = StandardStackTracePrinter.rootLast();
    assertThatCleanedStackTraceMatches(printer, exception, standardStackTrace());
  }

  @Test
  void rootLastPrintsStackTraceThatMatchesJvm() {
    Throwable exception = TestException.create();
    Writer printedJvmStackTrace = new StringWriter();
    exception.printStackTrace(new PrintWriter(printedJvmStackTrace));
    StandardStackTracePrinter printer = StandardStackTracePrinter.rootLast();
    assertThatCleanedStackTraceMatches(printer, exception,
        TestException.withoutLineNumbers(printedJvmStackTrace.toString()));
  }

  @Test
  void rootFirstPrintsStackTrace() {
    Throwable exception = TestException.create();
    StandardStackTracePrinter printer = StandardStackTracePrinter.rootFirst();
    assertThatCleanedStackTraceMatches(printer, exception, """
            java.lang.RuntimeException: root
            \tat infra.app.logging.TestException.createTestException(TestException.java:NN)
            \t... 1 more
            Wrapped by: java.lang.RuntimeException: cause
            \tat infra.app.logging.TestException.createCause(TestException.java:NN)
            \tat infra.app.logging.TestException.createTestException(TestException.java:NN)
            \t... 1 more
            Wrapped by: java.lang.RuntimeException: exception
            \tat infra.app.logging.TestException.actualCreateException(TestException.java:NN)
            \tat infra.app.logging.TestException.createException(TestException.java:NN)
            \tat infra.app.logging.TestException.createTestException(TestException.java:NN)
            \tat infra.app.logging.TestException$CreatorThread.run(TestException.java:NN)
            \tSuppressed: java.lang.RuntimeException: suppressed
            \t\tat infra.app.logging.TestException.createTestException(TestException.java:NN)
            \t\t... 1 more
            """);
  }

  @Test
  void withCommonFramesWhenRootLastPrintsAllFrames() {
    Throwable exception = TestException.create();
    StandardStackTracePrinter printer = StandardStackTracePrinter.rootLast().withCommonFrames();
    assertThatCleanedStackTraceMatches(printer, exception, """
            java.lang.RuntimeException: exception
            \tat infra.app.logging.TestException.actualCreateException(TestException.java:NN)
            \tat infra.app.logging.TestException.createException(TestException.java:NN)
            \tat infra.app.logging.TestException.createTestException(TestException.java:NN)
            \tat infra.app.logging.TestException$CreatorThread.run(TestException.java:NN)
            \tSuppressed: java.lang.RuntimeException: suppressed
            \t\tat infra.app.logging.TestException.createTestException(TestException.java:NN)
            \t\tat infra.app.logging.TestException$CreatorThread.run(TestException.java:NN)
            Caused by: java.lang.RuntimeException: cause
            \tat infra.app.logging.TestException.createCause(TestException.java:NN)
            \tat infra.app.logging.TestException.createTestException(TestException.java:NN)
            \tat infra.app.logging.TestException$CreatorThread.run(TestException.java:NN)
            Caused by: java.lang.RuntimeException: root
            \tat infra.app.logging.TestException.createTestException(TestException.java:NN)
            \tat infra.app.logging.TestException$CreatorThread.run(TestException.java:NN)
            """);
  }

  @Test
  void withCommonFramesWhenRootFirstPrintsAllFrames() {
    Throwable exception = TestException.create();
    StandardStackTracePrinter printer = StandardStackTracePrinter.rootFirst().withCommonFrames();
    assertThatCleanedStackTraceMatches(printer, exception, """
            java.lang.RuntimeException: root
            \tat infra.app.logging.TestException.createTestException(TestException.java:NN)
            \tat infra.app.logging.TestException$CreatorThread.run(TestException.java:NN)
            Wrapped by: java.lang.RuntimeException: cause
            \tat infra.app.logging.TestException.createCause(TestException.java:NN)
            \tat infra.app.logging.TestException.createTestException(TestException.java:NN)
            \tat infra.app.logging.TestException$CreatorThread.run(TestException.java:NN)
            Wrapped by: java.lang.RuntimeException: exception
            \tat infra.app.logging.TestException.actualCreateException(TestException.java:NN)
            \tat infra.app.logging.TestException.createException(TestException.java:NN)
            \tat infra.app.logging.TestException.createTestException(TestException.java:NN)
            \tat infra.app.logging.TestException$CreatorThread.run(TestException.java:NN)
            \tSuppressed: java.lang.RuntimeException: suppressed
            \t\tat infra.app.logging.TestException.createTestException(TestException.java:NN)
            \t\tat infra.app.logging.TestException$CreatorThread.run(TestException.java:NN)
            """);
  }

  @Test
  void withoutSuppressedHidesSuppressed() {
    Throwable exception = TestException.create();
    StandardStackTracePrinter printer = StandardStackTracePrinter.rootLast().withoutSuppressed();
    assertThatCleanedStackTraceMatches(printer, exception, """
            java.lang.RuntimeException: exception
            \tat infra.app.logging.TestException.actualCreateException(TestException.java:NN)
            \tat infra.app.logging.TestException.createException(TestException.java:NN)
            \tat infra.app.logging.TestException.createTestException(TestException.java:NN)
            \tat infra.app.logging.TestException$CreatorThread.run(TestException.java:NN)
            Caused by: java.lang.RuntimeException: cause
            \tat infra.app.logging.TestException.createCause(TestException.java:NN)
            \tat infra.app.logging.TestException.createTestException(TestException.java:NN)
            \t... 1 more
            Caused by: java.lang.RuntimeException: root
            \tat infra.app.logging.TestException.createTestException(TestException.java:NN)
            \t... 1 more
            """);
  }

  @Test
  void withMaximumLengthWhenNegativeThrowsException() {
    assertThatIllegalArgumentException()
      .isThrownBy(() -> StandardStackTracePrinter.rootFirst().withMaximumLength(0))
      .withMessage("'maximumLength' must be 3 or higher");
  }

  @Test
  void withMaximumLengthWhenLengthIsTooShortThrowsException() {
    assertThatIllegalArgumentException().isThrownBy(() -> StandardStackTracePrinter.rootLast().withMaximumLength(2))
      .withMessage("'maximumLength' must be 3 or higher");
  }

  @Test
  void withMaximumLengthTruncatesOutput() {
    Throwable exception = TestException.create();
    StandardStackTracePrinter printer = StandardStackTracePrinter.rootFirst().withMaximumLength(14);
    assertThat(printer.printStackTraceToString(exception)).isEqualTo("java.lang.R...");
  }

  @ParameterizedTest
  @ValueSource(ints = { 0, 1, 2 })
  void withMaximumLengthWhenStackTraceFitsDoesNotTruncate(int extraLength) {
    Throwable exception = TestException.create();
    StandardStackTracePrinter printer = StandardStackTracePrinter.rootLast().withLineSeparator("\n");
    String complete = printer.printStackTraceToString(exception);
    String actual = printer.withMaximumLength(complete.length() + extraLength).printStackTraceToString(exception);
    assertThat(actual).isEqualTo(complete);
  }

  @Test
  void withMaximumLengthAtLineBoundaryIndicatesTruncation() {
    Throwable exception = TestException.create();
    StandardStackTracePrinter printer = StandardStackTracePrinter.rootLast().withLineSeparator("\n");
    String complete = printer.printStackTraceToString(exception);
    int maximumLength = complete.indexOf('\n') + 1 + 3;
    String actual = printer.withMaximumLength(maximumLength).printStackTraceToString(exception);
    assertThat(actual).isEqualTo(complete.substring(0, maximumLength - 3) + "...");
  }

  @ParameterizedTest
  @ValueSource(ints = { 3, 4, 14, 32, 100 })
  void withMaximumLengthIncludesEllipsisWithinLimit(int maximumLength) {
    Throwable exception = TestException.create();
    StandardStackTracePrinter printer = StandardStackTracePrinter.rootLast().withLineSeparator("\n");
    String complete = printer.printStackTraceToString(exception);
    String expected = complete.substring(0, maximumLength - 3) + "...";
    assertThat(printer.withMaximumLength(maximumLength).printStackTraceToString(exception)).isEqualTo(expected);
  }

  @Test
  void withMaximumThrowableDepthWhenNegativeThrowsException() {
    assertThatIllegalArgumentException()
      .isThrownBy(() -> StandardStackTracePrinter.rootFirst().withMaximumThrowableDepth(0))
      .withMessage("'maximumThrowableDepth' must be positive");
  }

  @Test
  void withMaximumThrowableDepthFiltersElements() {
    Throwable exception = TestException.create();
    StandardStackTracePrinter printer = StandardStackTracePrinter.rootFirst().withMaximumThrowableDepth(1);
    assertThatCleanedStackTraceMatches(printer, exception, """
            java.lang.RuntimeException: root
            \tat infra.app.logging.TestException.createTestException(TestException.java:NN)
            \t... 1 more
            Wrapped by: java.lang.RuntimeException: cause
            \tat infra.app.logging.TestException.createCause(TestException.java:NN)
            \t... 1 filtered
            \t... 1 more
            Wrapped by: java.lang.RuntimeException: exception
            \tat infra.app.logging.TestException.actualCreateException(TestException.java:NN)
            \t... 3 filtered
            \tSuppressed: java.lang.RuntimeException: suppressed
            \t\tat infra.app.logging.TestException.createTestException(TestException.java:NN)
            \t\t... 1 more
            """);
  }

  @Test
  void withMaximumThrowableDepthAndCommonFramesFiltersElements() {
    Throwable exception = TestException.create();
    StandardStackTracePrinter printer = StandardStackTracePrinter.rootFirst()
      .withCommonFrames()
      .withMaximumThrowableDepth(2);
    assertThatCleanedStackTraceMatches(printer, exception, """
            java.lang.RuntimeException: root
            \tat infra.app.logging.TestException.createTestException(TestException.java:NN)
            \tat infra.app.logging.TestException$CreatorThread.run(TestException.java:NN)
            Wrapped by: java.lang.RuntimeException: cause
            \tat infra.app.logging.TestException.createCause(TestException.java:NN)
            \tat infra.app.logging.TestException.createTestException(TestException.java:NN)
            \t... 1 filtered
            Wrapped by: java.lang.RuntimeException: exception
            \tat infra.app.logging.TestException.actualCreateException(TestException.java:NN)
            \tat infra.app.logging.TestException.createException(TestException.java:NN)
            \t... 2 filtered
            \tSuppressed: java.lang.RuntimeException: suppressed
            \t\tat infra.app.logging.TestException.createTestException(TestException.java:NN)
            \t\tat infra.app.logging.TestException$CreatorThread.run(TestException.java:NN)
            """);
  }

  @Test
  @SuppressWarnings("NullAway") // Test null check
  void withFilterWhenPredicateIsNullThrowsException() {
    assertThatIllegalArgumentException().isThrownBy(() -> StandardStackTracePrinter.rootFirst().withFilter(null))
      .withMessage("Predicate is required");
  }

  @Test
  void withFilterWhenFilterMatches() {
    StandardStackTracePrinter printer = StandardStackTracePrinter.rootFirst()
      .withFilter(IllegalStateException.class::isInstance);
    assertThat(printer.printStackTraceToString(new IllegalStateException("test"))).isNotEmpty();
  }

  @Test
  void withFilterWhenFilterDoesNotMatch() {
    StandardStackTracePrinter printer = StandardStackTracePrinter.rootFirst()
      .withFilter(IllegalStateException.class::isInstance);
    assertThat(printer.printStackTraceToString(new RuntimeException("test"))).isEmpty();
  }

  @Test
  void withMultipleFiltersMustAllMatch() {
    StandardStackTracePrinter printer = StandardStackTracePrinter.rootFirst()
      .withFilter(IllegalStateException.class::isInstance)
      .withFilter((ex) -> "test".equals(ex.getMessage()));
    assertThat(printer.printStackTraceToString(new IllegalStateException("test"))).isNotEmpty();
    assertThat(printer.printStackTraceToString(new IllegalStateException("nope"))).isEmpty();
    assertThat(printer.printStackTraceToString(new RuntimeException("test"))).isEmpty();
  }

  @Test
  void withFrameFilter() {
    Throwable exception = TestException.create();
    StandardStackTracePrinter printer = StandardStackTracePrinter.rootFirst()
      .withCommonFrames()
      .withFrameFilter((index, element) -> element.getMethodName().startsWith("run"));
    assertThatCleanedStackTraceMatches(printer, exception, """
            java.lang.RuntimeException: root
            \t... 1 filtered
            \tat infra.app.logging.TestException$CreatorThread.run(TestException.java:NN)
            Wrapped by: java.lang.RuntimeException: cause
            \t... 2 filtered
            \tat infra.app.logging.TestException$CreatorThread.run(TestException.java:NN)
            Wrapped by: java.lang.RuntimeException: exception
            \t... 3 filtered
            \tat infra.app.logging.TestException$CreatorThread.run(TestException.java:NN)
            \tSuppressed: java.lang.RuntimeException: suppressed
            \t\t... 1 filtered
            \t\tat infra.app.logging.TestException$CreatorThread.run(TestException.java:NN)
            """);
  }

  @Test
  void withLineSeparatorUsesLineSeparator() {
    Throwable exception = TestException.create();
    StandardStackTracePrinter printer = StandardStackTracePrinter.rootLast().withLineSeparator("!");
    assertThatCleanedStackTraceMatches(printer, exception, standardStackTrace().replace("\n", "!"));
  }

  @Test
  @SuppressWarnings("NullAway") // Test null check
  void withFormatterWhenFormatterIsNullThrowsException() {
    assertThatIllegalArgumentException().isThrownBy(() -> StandardStackTracePrinter.rootLast().withFormatter(null))
      .withMessage("Formatter is required");
  }

  @Test
  void withFormatterFormatsThrowable() {
    Throwable exception = TestException.create();
    StandardStackTracePrinter printer = StandardStackTracePrinter.rootLast()
      .withFormatter((throwable) -> ClassUtils.getShortName(throwable.getClass()) + ": "
          + throwable.getLocalizedMessage());
    assertThatCleanedStackTraceMatches(printer, exception, """
            RuntimeException: exception
            \tat infra.app.logging.TestException.actualCreateException(TestException.java:NN)
            \tat infra.app.logging.TestException.createException(TestException.java:NN)
            \tat infra.app.logging.TestException.createTestException(TestException.java:NN)
            \tat infra.app.logging.TestException$CreatorThread.run(TestException.java:NN)
            \tSuppressed: RuntimeException: suppressed
            \t\tat infra.app.logging.TestException.createTestException(TestException.java:NN)
            \t\t... 1 more
            Caused by: RuntimeException: cause
            \tat infra.app.logging.TestException.createCause(TestException.java:NN)
            \tat infra.app.logging.TestException.createTestException(TestException.java:NN)
            \t... 1 more
            Caused by: RuntimeException: root
            \tat infra.app.logging.TestException.createTestException(TestException.java:NN)
            \t... 1 more
            """);
  }

  @Test
  @SuppressWarnings("NullAway") // Test null check
  void withFrameFormatterWhenFormatterIsNullThrowsException() {
    assertThatIllegalArgumentException()
      .isThrownBy(() -> StandardStackTracePrinter.rootLast().withFrameFormatter(null))
      .withMessage("Frame formatter is required");
  }

  @Test
  void withFrameFormatterFormatsFrame() {
    Throwable exception = TestException.create();
    StandardStackTracePrinter printer = StandardStackTracePrinter.rootLast()
      .withFrameFormatter(
          (element) -> ClassUtils.getShortName(element.getClassName()) + "." + element.getMethodName());
    assertThat(printer.printStackTraceToString(exception)).isEqualToNormalizingNewlines("""
            java.lang.RuntimeException: exception
            \tat TestException.actualCreateException
            \tat TestException.createException
            \tat TestException.createTestException
            \tat TestException.CreatorThread.run
            \tSuppressed: java.lang.RuntimeException: suppressed
            \t\tat TestException.createTestException
            \t\t... 1 more
            Caused by: java.lang.RuntimeException: cause
            \tat TestException.createCause
            \tat TestException.createTestException
            \t... 1 more
            Caused by: java.lang.RuntimeException: root
            \tat TestException.createTestException
            \t... 1 more
            """);
  }

  @Test
  void withHashesFunctionPrintsStackTraceWithHashes() {
    Throwable exception = TestException.create();
    StandardStackTracePrinter printer = StandardStackTracePrinter.rootLast()
      .withHashes((frame) -> Objects.hash(frame.getClassName(), frame.getMethodName()));
    assertThatCleanedStackTraceMatches(printer, exception, """
            <#6deec4f6> java.lang.RuntimeException: exception
            \tat infra.app.logging.TestException.actualCreateException(TestException.java:NN)
            \tat infra.app.logging.TestException.createException(TestException.java:NN)
            \tat infra.app.logging.TestException.createTestException(TestException.java:NN)
            \tat infra.app.logging.TestException$CreatorThread.run(TestException.java:NN)
            \tSuppressed: <#1e7d1003> java.lang.RuntimeException: suppressed
            \t\tat infra.app.logging.TestException.createTestException(TestException.java:NN)
            \t\t... 1 more
            Caused by: <#e3b6c97b> java.lang.RuntimeException: cause
            \tat infra.app.logging.TestException.createCause(TestException.java:NN)
            \tat infra.app.logging.TestException.createTestException(TestException.java:NN)
            \t... 1 more
            Caused by: <#1e7d1003> java.lang.RuntimeException: root
            \tat infra.app.logging.TestException.createTestException(TestException.java:NN)
            \t... 1 more
            """);
  }

  @Test
  void withHashesPrintsStackTraceWithHashes() {
    Throwable exception = TestException.create();
    StandardStackTracePrinter printer = StandardStackTracePrinter.rootLast().withHashes();
    assertThat(printer.printStackTraceToString(exception)).containsPattern("<#[0-9a-f]{8}>");
  }

  private String standardStackTrace() {
    return """
            java.lang.RuntimeException: exception
            \tat infra.app.logging.TestException.actualCreateException(TestException.java:NN)
            \tat infra.app.logging.TestException.createException(TestException.java:NN)
            \tat infra.app.logging.TestException.createTestException(TestException.java:NN)
            \tat infra.app.logging.TestException$CreatorThread.run(TestException.java:NN)
            \tSuppressed: java.lang.RuntimeException: suppressed
            \t\tat infra.app.logging.TestException.createTestException(TestException.java:NN)
            \t\t... 1 more
            Caused by: java.lang.RuntimeException: cause
            \tat infra.app.logging.TestException.createCause(TestException.java:NN)
            \tat infra.app.logging.TestException.createTestException(TestException.java:NN)
            \t... 1 more
            Caused by: java.lang.RuntimeException: root
            \tat infra.app.logging.TestException.createTestException(TestException.java:NN)
            \t... 1 more
            """;
  }

  private void assertThatCleanedStackTraceMatches(StandardStackTracePrinter printer, Throwable throwable,
      String expected) {
    String actual = printer.printStackTraceToString(throwable);
    assertThat(TestException.withoutLineNumbers(actual)).isEqualToNormalizingNewlines(expected);
  }

}
