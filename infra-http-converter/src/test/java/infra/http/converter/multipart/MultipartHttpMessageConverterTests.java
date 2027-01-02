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

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import infra.core.ResolvableType;
import infra.http.MediaType;
import infra.http.MockHttpOutputMessage;
import infra.http.converter.HttpMessageNotReadableException;
import infra.test.mock.http.MockHttpInputMessage;
import infra.util.MultiValueMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.never;
import static org.mockito.BDDMockito.spy;
import static org.mockito.BDDMockito.then;

class MultipartHttpMessageConverterTests {

  private static final ResolvableType PARTS = ResolvableType.forClassWithGenerics(MultiValueMap.class, String.class, Part.class);

  private final MultipartHttpMessageConverter converter = new MultipartHttpMessageConverter();

  @Test
  void onlyReadsMultipartMapsOfParts() {
    var strings = ResolvableType.forClassWithGenerics(MultiValueMap.class, String.class, String.class);
    assertThat(converter.canRead(PARTS, MediaType.MULTIPART_FORM_DATA)).isTrue();
    assertThat(converter.canRead(PARTS, MediaType.MULTIPART_MIXED)).isTrue();
    assertThat(converter.canRead(PARTS, MediaType.MULTIPART_RELATED)).isTrue();
    assertThat(converter.canRead(strings, MediaType.MULTIPART_FORM_DATA)).isFalse();
    assertThat(converter.canRead(PARTS, MediaType.APPLICATION_FORM_URLENCODED)).isFalse();
    assertThat(converter.canRead(PARTS, MediaType.APPLICATION_JSON)).isFalse();
    assertThat(converter.canWrite(MultiValueMap.class, MediaType.MULTIPART_FORM_DATA)).isTrue();
    assertThat(converter.canWrite(MultiValueMap.class, MediaType.APPLICATION_FORM_URLENCODED)).isFalse();
  }

  @Test
  void roundTripsTextFieldsAndDoesNotCloseTheMessageStream() throws IOException {
    var form = MultiValueMap.<String, String>forLinkedHashMap();
    form.add("tag", "你好");
    form.add("tag", "");
    var output = new MockHttpOutputMessage();
    converter.write(form, MediaType.MULTIPART_FORM_DATA, output);

    var input = spy(new ByteArrayInputStream(output.getBodyAsBytes()));
    var message = new MockHttpInputMessage(input);
    message.getHeaders().setContentType(output.getHeaders().getContentType());
    var parts = converter.read(PARTS, message, null);
    then(input).should(never()).close();
    input.close();
    assertThat(parts.get("tag")).extracting(Part::getContentAsString).containsExactly("你好", "");
  }

  @Test
  void spillsFilesOnlyAfterTheMemoryLimitAndEnforcesTheDiskLimit() throws IOException {
    converter.setMaxInMemorySize(3);
    converter.setMaxDiskUsagePerPart(4);
    Part memory = readFile("abc");
    assertThat(memory.isInMemory()).isTrue();
    Part disk = readFile("abcd");
    try {
      assertThat(disk.isInMemory()).isFalse();
      assertThat(disk.getContentAsString()).isEqualTo("abcd");
    }
    finally {
      disk.cleanup();
    }
    assertThatThrownBy(() -> readFile("abcde")).isInstanceOf(HttpMessageNotReadableException.class)
            .hasCauseInstanceOf(MultipartSizeException.class).hasMessageContaining("disk limit");

    converter.setMaxInMemorySize(-1);
    assertThat(readFile("abcde").isInMemory()).isTrue();
  }

  @Test
  void rejectsOversizedFormFieldsAndHeaders() {
    converter.setMaxInMemorySize(2);
    var message = message("--b\r\nContent-Disposition: form-data; name=\"tag\"\r\n\r\nabc\r\n--b--\r\n");
    assertThatThrownBy(() -> converter.read(PARTS, message, null)).isInstanceOf(HttpMessageNotReadableException.class)
            .hasCauseInstanceOf(MultipartSizeException.class).hasMessageContaining("in-memory limit");

    converter.setMaxHeadersSize(10);
    assertThatThrownBy(() -> readFile("a")).isInstanceOf(HttpMessageNotReadableException.class)
            .hasCauseInstanceOf(MultipartSizeException.class).hasMessageContaining("Header");
  }

  @Test
  void countsRepeatedNamesAndSupportsUnlimitedParts() throws IOException {
    String data = "--b\r\nContent-Disposition: form-data; name=\"tag\"\r\n\r\nabc\r\n".repeat(51) + "--b--\r\n";
    assertThatThrownBy(() -> converter.read(PARTS, message(data), null)).isInstanceOf(HttpMessageNotReadableException.class)
            .hasCauseInstanceOf(MultipartFieldCountLimitException.class).hasMessageContaining("50");
    converter.setMaxParts(-1);
    assertThat(converter.read(PARTS, message(data), null).get("tag")).hasSize(51);
  }

  private Part readFile(String data) throws IOException {
    String body = "--b\r\nContent-Disposition: form-data; name=\"file\"; filename=\"data.txt\"\r\n\r\n" + data + "\r\n--b--\r\n";
    return converter.read(PARTS, message(body), null).getFirst("file");
  }

  private static MockHttpInputMessage message(String body) {
    var message = new MockHttpInputMessage(body.getBytes(StandardCharsets.UTF_8));
    message.getHeaders().setContentType(MediaType.parseMediaType("multipart/form-data; boundary=b"));
    return message;
  }

  @Test
  void relatedPartsRetainNamesAndUseMessageCharset() throws IOException {
    var message = new MockHttpInputMessage(("--b\r\nContent-Disposition: inline; name=\"title\"\r\n\r\n"
            + "café\r\n--b--\r\n").getBytes(StandardCharsets.ISO_8859_1));
    message.getHeaders().setContentType(MediaType.parseMediaType("multipart/related; boundary=b; charset=ISO-8859-1"));
    var parts = converter.read(PARTS, message, null);
    assertThat(parts.getFirst("title").getContentAsString()).isEqualTo("café");
  }

  @Test
  void rejectsMissingAndMismatchedBoundariesAndUnnamedFormFields() {
    var message = new MockHttpInputMessage("--b\r\n\r\nvalue\r\n--b--\r\n".getBytes(StandardCharsets.UTF_8));
    message.getHeaders().setContentType(MediaType.MULTIPART_FORM_DATA);
    assertThatThrownBy(() -> converter.read(PARTS, message, null))
            .isInstanceOf(HttpMessageNotReadableException.class).hasMessageContaining("boundary");
    message.getHeaders().setContentType(MediaType.parseMediaType("multipart/form-data; boundary=b"));
    assertThatThrownBy(() -> converter.read(PARTS, message, null))
            .isInstanceOf(HttpMessageNotReadableException.class).hasMessageContaining("missing its name");

    var mismatch = new MockHttpInputMessage("--other--\r\n".getBytes(StandardCharsets.UTF_8));
    mismatch.getHeaders().setContentType(message.getContentType());
    assertThatThrownBy(() -> converter.read(PARTS, mismatch, null)).isInstanceOf(HttpMessageNotReadableException.class);
  }

}
