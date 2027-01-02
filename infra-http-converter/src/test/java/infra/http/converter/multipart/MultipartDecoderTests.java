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

package infra.http.converter.multipart;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import infra.http.MediaType;
import infra.test.mock.http.MockHttpInputMessage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MultipartDecoderTests {

  @Test
  void emptyMultipartMessage() throws IOException {
    var parser = new MultipartDecoder();

    assertThat(parser.parseMessage(multipartMessage("--test--\r\n"))).isEmpty();
  }

  @Test
  void malformedMessageCleansUpStoredParts(@TempDir Path tempDir) {
    var parser = new MultipartDecoder();
    parser.setTempRepository(tempDir);
    parser.setThreshold(1);
    var message = multipartMessage("""
            --test\r
            Content-Disposition: form-data; name="file"; filename="data.txt"\r
            \r
            file content\r
            --test\r
            Content-Disposition: form-data; name="field"; filename="incomplete.txt"\r
            \r
            no closing boundary\r
            """);

    assertThatThrownBy(() -> parser.parseMessage(message)).isInstanceOf(MalformedStreamException.class);
    assertThat(tempDir).isEmptyDirectory();
  }

  @Test
  void messagePartCountIncludesRepeatedNames(@TempDir Path tempDir) {
    var parser = new MultipartDecoder();
    parser.setTempRepository(tempDir);
    parser.setThreshold(1);
    parser.setMaxFields(2);
    var message = multipartMessage("""
            --test\r
            Content-Disposition: form-data; name="field"; filename="value.txt"\r
            \r
            first\r
            --test\r
            Content-Disposition: form-data; name="field"; filename="value.txt"\r
            \r
            second\r
            --test\r
            Content-Disposition: form-data; name="field"; filename="value.txt"\r
            \r
            third\r
            --test--\r
            """);

    assertThatThrownBy(() -> parser.parseMessage(message)).isInstanceOf(MultipartFieldCountLimitException.class);
    assertThat(tempDir).isEmptyDirectory();
  }

  @Test
  void oversizedMessagePartCleansUpTemporaryFile(@TempDir Path tempDir) {
    var parser = new MultipartDecoder(StandardCharsets.UTF_8, 1024, 1024, 2048, 10);
    parser.setTempRepository(tempDir);
    var message = multipartMessage("--test\r\nContent-Disposition: form-data; name=\"field\"; filename=\"test\"\r\n\r\n"
            + "x".repeat(8192) + "\r\n--test--\r\n");

    assertThatThrownBy(() -> parser.parseMessage(message)).isInstanceOf(MultipartSizeException.class);
    assertThat(tempDir).isEmptyDirectory();
  }

  private static MockHttpInputMessage multipartMessage(String body) {
    var message = new MockHttpInputMessage(body.getBytes(StandardCharsets.UTF_8));
    message.getHeaders().setContentType(MediaType.parseMediaType("multipart/form-data; boundary=test"));
    return message;
  }

}
