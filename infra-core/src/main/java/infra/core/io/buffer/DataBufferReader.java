/*
 * Copyright 2017 - 2027 the TODAY authors.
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

package infra.core.io.buffer;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;

import infra.util.Assert;
import infra.util.StreamUtils;

/**
 * Blocking, sequential access to a stream of data buffers. The source owner
 * remains responsible for closing the source, including after a read failure.
 *
 * @author <a href="https://github.com/TAKETODAY">海子 Yang</a>
 * @since 1.0
 */
@FunctionalInterface
public interface DataBufferReader {

  /**
   * Read the next non-empty buffer, blocking until data or end of input is
   * available. The caller owns the returned buffer and must
   * {@link DataBuffer#release() release} it when done. Subsequent reads do
   * not invalidate earlier buffers.
   *
   * @return the next buffer, or {@code null} at end of input
   * @throws IOException if reading fails
   */
  @Nullable
  DataBuffer read() throws IOException;

  /**
   * Read from the current position of the given stream in chunks of up to
   * {@value StreamUtils#BUFFER_SIZE} bytes, without closing the stream.
   */
  static DataBufferReader forInputStream(InputStream inputStream) {
    return forInputStream(inputStream, StreamUtils.BUFFER_SIZE);
  }

  /**
   * Read from the current position of the given stream without closing it.
   *
   * @param inputStream the source stream
   * @param bufferSize the maximum number of bytes per buffer
   */
  static DataBufferReader forInputStream(InputStream inputStream, int bufferSize) {
    Assert.notNull(inputStream, "inputStream is required");
    Assert.isTrue(bufferSize > 0, "bufferSize must be positive");
    return () -> {
      byte[] bytes = new byte[bufferSize];
      int count = inputStream.read(bytes, 0, bufferSize);
      return count == -1 ? null : DefaultDataBufferFactory.sharedInstance.wrap(bytes, 0, count);
    };
  }

}
