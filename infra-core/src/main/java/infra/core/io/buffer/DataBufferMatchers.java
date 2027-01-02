/*
 * Copyright 2002-present the original author or authors.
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

// Modifications Copyright 2017 - 2027 the TODAY authors.

package infra.core.io.buffer;

import infra.lang.Constant;
import infra.util.Assert;

/**
 * Shared matcher implementations that can be loaded without Reactive Streams.
 */
final class DataBufferMatchers {

  private DataBufferMatchers() {
  }

  static DataBufferMatcher create(byte[]... delimiters) {
    Assert.notEmpty(delimiters, "Delimiters must not be empty");
    return delimiters.length == 1 ? createMatcher(delimiters[0]) : new CompositeMatcher(delimiters);
  }

  static NestedMatcher createMatcher(byte[] delimiter) {
    Assert.notNull(delimiter, "delimiter is required");
    return switch (delimiter.length) {
      case 0 -> throw new IllegalArgumentException("Delimiter must not be empty");
      case 1 -> delimiter[0] == 10 ? SingleByteMatcher.NEWLINE_MATCHER : new SingleByteMatcher(delimiter);
      case 2 -> new TwoByteMatcher(delimiter);
      default -> new KnuthMorrisPrattMatcher(delimiter);
    };
  }

  /**
   * Matcher that supports searching for multiple delimiters.
   */
  private static class CompositeMatcher implements DataBufferMatcher {

    private static final byte[] NO_DELIMITER = Constant.EMPTY_BYTES;

    private final NestedMatcher[] matchers;

    byte[] longestDelimiter = NO_DELIMITER;

    CompositeMatcher(byte[][] delimiters) {
      this.matchers = initMatchers(delimiters);
    }

    private static NestedMatcher[] initMatchers(byte[][] delimiters) {
      NestedMatcher[] matchers = new NestedMatcher[delimiters.length];
      for (int i = 0; i < delimiters.length; i++) {
        matchers[i] = createMatcher(delimiters[i]);
      }
      return matchers;
    }

    @Override
    public int match(DataBuffer dataBuffer) {
      this.longestDelimiter = NO_DELIMITER;

      for (int pos = dataBuffer.readPosition(); pos < dataBuffer.writePosition(); pos++) {
        byte b = dataBuffer.getByte(pos);

        for (NestedMatcher matcher : this.matchers) {
          if (matcher.match(b) && matcher.delimiter().length > this.longestDelimiter.length) {
            this.longestDelimiter = matcher.delimiter();
          }
        }

        if (this.longestDelimiter != NO_DELIMITER) {
          reset();
          return pos;
        }
      }
      return -1;
    }

    @Override
    public byte[] delimiter() {
      Assert.state(longestDelimiter != NO_DELIMITER, "'delimiter' not set");
      return longestDelimiter;
    }

    @Override
    public void reset() {
      for (NestedMatcher matcher : this.matchers) {
        matcher.reset();
      }
    }
  }

  /**
   * Matcher that can be nested within {@link CompositeMatcher} where multiple
   * matchers advance together using the same index, one byte at a time.
   */
  private interface NestedMatcher extends DataBufferMatcher {

    /**
     * Perform a match against the next byte of the stream and return true
     * if the delimiter is fully matched.
     */
    boolean match(byte b);
  }

  /**
   * Matcher for a single byte delimiter.
   */
  private static class SingleByteMatcher implements NestedMatcher {

    static SingleByteMatcher NEWLINE_MATCHER = new SingleByteMatcher(new byte[] { 10 });

    private final byte[] delimiter;

    SingleByteMatcher(byte[] delimiter) {
      Assert.isTrue(delimiter.length == 1, "Expected a 1 byte delimiter");
      this.delimiter = delimiter;
    }

    @Override
    public int match(DataBuffer dataBuffer) {
      int start = dataBuffer.readPosition();
      int end = dataBuffer.writePosition();
      return dataBuffer.forEach(start, end - start, b -> !this.match(b));
    }

    @Override
    public boolean match(byte b) {
      return this.delimiter[0] == b;
    }

    @Override
    public byte[] delimiter() {
      return this.delimiter;
    }

    @Override
    public void reset() {
    }
  }

  /**
   * Base class for a {@link NestedMatcher}.
   */
  private abstract static class AbstractNestedMatcher implements NestedMatcher {
    public int matches = 0;
    public final byte[] delimiter;

    protected AbstractNestedMatcher(byte[] delimiter) {
      this.delimiter = delimiter;
    }

    @Override
    public int match(DataBuffer dataBuffer) {
      int start = dataBuffer.readPosition();
      int end = dataBuffer.writePosition();
      int matchPosition = dataBuffer.forEach(start, end - start, b -> !this.match(b));
      if (matchPosition != -1) {
        reset();
      }
      return matchPosition;
    }

    @Override
    public boolean match(byte b) {
      if (b == this.delimiter[this.matches]) {
        this.matches++;
        return this.matches == delimiter.length;
      }
      return false;
    }

    @Override
    public byte[] delimiter() {
      return this.delimiter;
    }

    @Override
    public void reset() {
      this.matches = 0;
    }
  }

  /**
   * Matcher with a 2 byte delimiter that does not benefit from a
   * Knuth-Morris-Pratt suffix-prefix table.
   */
  private static class TwoByteMatcher extends AbstractNestedMatcher {

    protected TwoByteMatcher(byte[] delimiter) {
      super(delimiter);
      Assert.isTrue(delimiter.length == 2, "Expected a 2-byte delimiter");
    }

    @Override
    public boolean match(byte b) {
      if (matches > 0 && b != delimiter()[matches]) {
        matches = 0;
      }
      return super.match(b);
    }
  }

  /**
   * Implementation of {@link DataBufferMatcher} that uses the Knuth-Morris-Pratt algorithm.
   *
   * @see <a href="https://www.nayuki.io/page/knuth-morris-pratt-string-matching">Knuth-Morris-Pratt string matching</a>
   */
  private static class KnuthMorrisPrattMatcher extends AbstractNestedMatcher {
    private final int[] table;

    public KnuthMorrisPrattMatcher(byte[] delimiter) {
      super(delimiter);
      this.table = longestSuffixPrefixTable(delimiter);
    }

    private static int[] longestSuffixPrefixTable(byte[] delimiter) {
      int[] result = new int[delimiter.length];
      result[0] = 0;
      for (int i = 1; i < delimiter.length; i++) {
        int j = result[i - 1];
        while (j > 0 && delimiter[i] != delimiter[j]) {
          j = result[j - 1];
        }
        if (delimiter[i] == delimiter[j]) {
          j++;
        }
        result[i] = j;
      }
      return result;
    }

    @Override
    public boolean match(byte b) {
      while (matches > 0 && b != delimiter[matches]) {
        matches = table[matches - 1];
      }
      return super.match(b);
    }
  }

}
