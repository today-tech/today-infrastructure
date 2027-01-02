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

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class DataBufferReaderTests {

  @Test
  void returnsIndependentChunksAndMatchesAcrossReads() throws IOException {
    var reader = DataBufferReader.forInputStream(new ByteArrayInputStream(new byte[] { 0, 1, 2, 3, 4 }), 3);
    var first = reader.read();
    var second = reader.read();
    assertThat(first).isNotNull();
    assertThat(second).isNotNull();
    try {
      assertThat(reader.read()).isNull();
      assertThat(reader.read()).isNull();
      var matcher = DataBuffer.matcher(new byte[] { 2, 3 }, new byte[] { 1, 2, 3 });
      assertThat(matcher.match(first)).isEqualTo(-1);
      assertThat(matcher.match(second)).isZero();
      assertThat(matcher.delimiter()).containsExactly(1, 2, 3);
      assertThat(first.readBytes()).containsExactly(0, 1, 2);
      assertThat(second.readBytes()).containsExactly(3, 4);
    }
    finally {
      first.release();
      second.release();
    }
  }

  @Test
  void resetDiscardsPartialMatch() {
    var matcher = DataBuffer.matcher(new byte[] { 1, 2 });
    var buffer = DefaultDataBufferFactory.sharedInstance.wrap(new byte[] { 2, 1 });
    try {
      assertThat(matcher.match(buffer)).isEqualTo(-1);
      matcher.reset();
      assertThat(matcher.match(buffer)).isEqualTo(-1);
      assertThat(matcher.match(buffer)).isZero();
    }
    finally {
      buffer.release();
    }
  }

  @Test
  void rejectsInvalidArguments() {
    assertThatIllegalArgumentException().isThrownBy(() -> DataBufferReader.forInputStream(null));
    assertThatIllegalArgumentException().isThrownBy(() -> DataBufferReader.forInputStream(InputStream.nullInputStream(), 0));
    assertThatIllegalArgumentException().isThrownBy(DataBuffer::matcher);
    assertThatIllegalArgumentException().isThrownBy(() -> DataBuffer.matcher(new byte[0]));
  }

}
