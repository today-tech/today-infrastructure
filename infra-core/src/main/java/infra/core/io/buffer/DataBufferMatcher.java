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

/**
 * Find delimiters across consecutive data buffers without advancing their
 * read positions. Use a separate matcher for each input stream.
 *
 * @author Arjen Poutsma
 * @author Brian Clozel
 * @see DataBuffer#matcher(byte[])
 * @see DataBuffer#matcher(byte[]...)
 * @since 1.0
 */
public interface DataBufferMatcher {

  /**
   * Scan the readable bytes, retaining partial matches across calls.
   *
   * @return the index of the last byte of the first match in this buffer,
   * or {@code -1} if no delimiter has been completed
   */
  int match(DataBuffer dataBuffer);

  /**
   * Return the delimiter found by the most recent {@link #match} call.
   * Only invoke this method immediately after a successful match.
   */
  byte[] delimiter();

  /**
   * Discard any partial match before starting a new search.
   */
  void reset();

}
