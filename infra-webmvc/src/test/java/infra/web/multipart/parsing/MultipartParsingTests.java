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

package infra.web.multipart.parsing;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import infra.http.converter.multipart.MultipartBoundaryException;
import infra.http.converter.multipart.MultipartFieldCountLimitException;
import infra.http.converter.multipart.Part;
import infra.web.MultipartException;
import infra.web.mock.MockRequest;
import infra.web.mock.MockServerHttpExchange;
import infra.web.multipart.MultipartRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * @author <a href="https://github.com/TAKETODAY">海子 Yang</a>
 * @since 1.0
 */
class MultipartParsingTests {

  /**
   * The content type used in several tests.
   */
  public static final String CONTENT_TYPE = "multipart/form-data; boundary=---1234";

  private final DefaultMultipartParser multipartParser = new DefaultMultipartParser();

  @Test
  void maxFields() {
    multipartParser.setMaxFields(1);
    assertThatThrownBy(() -> parseRequest("""
            -----1234\r
            content-disposition: form-data; name="field1"\r
            \r
            Joe Blow\r
            -----1234\r
            content-disposition: form-data; name="pics"\r
            Content-type: multipart/mixed; boundary=---9876\r
            \r
            -----9876\r
            Content-disposition: attachment; filename="file1.txt"\r
            Content-Type: text/plain\r
            \r
            ... contents of file1.txt ...\r
            -----9876--\r
            -----1234--\r
            """))
            .isInstanceOf(MultipartException.class)
            .hasCauseInstanceOf(MultipartFieldCountLimitException.class)
            .hasMessageContaining("Maximum part count 1 exceeded");
  }

  @Test
  void contentTypeAttachment() throws IOException {
    final var fileItems = parseRequest("""
            -----1234\r
            content-disposition: form-data; name="field1"\r
            \r
            Joe Blow\r
            -----1234\r
            content-disposition: form-data; name="pics"\r
            Content-type: multipart/mixed; boundary=---9876\r
            \r
            -----9876\r
            Content-disposition: attachment; filename="file1.txt"\r
            Content-Type: text/plain\r
            \r
            ... contents of file1.txt ...\r
            -----9876--\r
            -----1234--\r
            """);
    assertThat(fileItems).hasSize(2);

    final var field = fileItems.get(0);
    assertThat(field.getName()).isEqualTo("field1");
    assertThat(field.isFormField()).isTrue();
    assertThat(field.getContentAsString()).isEqualTo("Joe Blow");

    final var fileItem = fileItems.get(1);
    assertThat(fileItem.getName()).isEqualTo("pics");
    assertThat(fileItem.isFormField()).isFalse();
    assertThat(fileItem.getContentAsString()).isEqualTo("... contents of file1.txt ...");
    assertThat(fileItem.getContentTypeAsString()).isEqualTo("text/plain");
    assertThat(fileItem.getOriginalFilename()).isEqualTo("file1.txt");
  }

  /**
   * This is what the browser does if you submit the form without choosing a file.
   *
   */
  @Test
  void emptyFile() throws IOException {
    final var fileItems = parseRequest(
            "-----1234\r\n" +
                    "Content-Disposition: form-data; name=\"file\"; filename=\"\"\r\n" +
                    "\r\n" +
                    "\r\n" +
                    "-----1234--\r\n");
    assertThat(fileItems).hasSize(1);

    final var file = fileItems.get(0);
    assertThat(file.isFormField()).isFalse();
    assertThat(file.getContentAsString()).isEqualTo("");
    assertThat(file.getOriginalFilename()).isEqualTo("");
  }

  @Test
  void fileNameCaseSensitivity() throws IOException {

    final var fileItems = parseRequest(
            "-----1234\r\n" +
                    "Content-Disposition: form-data; "
                    + "name=\"FiLe\"; filename=\"FOO.tab\"\r\n" +
                    "Content-Type: text/whatever\r\n" +
                    "\r\n" +
                    "This is the content of the file\n" +
                    "\r\n" +
                    "-----1234--\r\n");

    assertThat(fileItems).hasSize(1);

    final var file = fileItems.get(0);
    assertThat(file.getName()).isEqualTo("FiLe");
    assertThat(file.getOriginalFilename()).isEqualTo("FOO.tab");
  }

  @Test
  public void fileUpload() throws IOException {

    final var fileItems = parseRequest("""
            -----1234\r
            Content-Disposition: \
            form-data; name="file"; filename="foo.tab"\r
            Content-Type: text/whatever\r
            \r
            This is the content of the file
            \r
            -----1234\r
            Content-Disposition: form-data; name="field"\r
            \r
            fieldValue\r
            -----1234\r
            Content-Disposition: form-data; name="multi"\r
            \r
            value1\r
            -----1234\r
            Content-Disposition: form-data; name="multi"\r
            \r
            value2\r
            -----1234--\r
            """);

    assertThat(fileItems).hasSize(4);

    final var file = fileItems.get(0);
    assertThat(file.getName()).isEqualTo("file");
    assertThat(file.isFormField()).isFalse();
    assertThat(file.getContentAsString()).isEqualTo("This is the content of the file\n");
    assertThat(file.getContentTypeAsString()).isEqualTo("text/whatever");
    assertThat(file.getOriginalFilename()).isEqualTo("foo.tab");

    final var field = fileItems.get(1);
    assertThat(field.getName()).isEqualTo("field");
    assertThat(field.isFormField()).isTrue();
    assertThat(field.getContentAsString()).isEqualTo("fieldValue");

    final var multi0 = fileItems.get(2);
    assertThat(multi0.getName()).isEqualTo("multi");
    assertThat(multi0.isFormField()).isTrue();
    assertThat(multi0.getContentAsString()).isEqualTo("value1");

    final var multi1 = fileItems.get(3);
    assertThat(multi1.getName()).isEqualTo("multi");
    assertThat(multi1.isFormField()).isTrue();
    assertThat(multi1.getContentAsString()).isEqualTo("value2");
  }

  @Test
  void fileUpload130() throws IOException {
    final String[] headerNames = { "SomeHeader", "OtherHeader", "YetAnotherHeader", "WhatAHeader" };
    final String[] headerValues = { "present", "Is there", "Here", "Is That" };

    final var fileItems = parseRequest(
            "-----1234\r\n" +
                    "Content-Disposition: form-data; name=\"file\"; "
                    + "filename=\"foo.tab\"\r\n" +
                    "Content-Type: text/whatever\r\n" +
                    headerNames[0] + ": " + headerValues[0] + "\r\n" +
                    "\r\n" +
                    "This is the content of the file\n" +
                    "\r\n" +
                    "-----1234\r\n" +
                    "Content-Disposition: form-data; \r\n" +
                    "\tname=\"field\"\r\n" +
                    headerNames[1] + ": " + headerValues[1] + "\r\n" +
                    "\r\n" +
                    "fieldValue\r\n" +
                    "-----1234\r\n" +
                    "Content-Disposition: form-data;\r\n" +
                    "     name=\"multi\"\r\n" +
                    headerNames[2] + ": " + headerValues[2] + "\r\n" +
                    "\r\n" +
                    "value1\r\n" +
                    "-----1234\r\n" +
                    "Content-Disposition: form-data; name=\"multi\"\r\n" +
                    headerNames[3] + ": " + headerValues[3] + "\r\n" +
                    "\r\n" +
                    "value2\r\n" +
                    "-----1234--\r\n");

    assertThat(fileItems).hasSize(4);

    final var file = fileItems.get(0);
    assertHeaders(headerNames, headerValues, file, 0);

    final var field = fileItems.get(1);
    assertHeaders(headerNames, headerValues, field, 1);

    final var multi0 = fileItems.get(2);
    assertHeaders(headerNames, headerValues, multi0, 2);

    final var multi1 = fileItems.get(3);
    assertHeaders(headerNames, headerValues, multi1, 3);
  }

  @Test
  void fileupload62() throws IOException {

    final var contentType = "multipart/form-data; boundary=AaB03x";
    final var request = """
            --AaB03x\r
            content-disposition: form-data; name="field1"\r
            \r
            Joe Blow\r
            --AaB03x\r
            content-disposition: form-data; name="pics"\r
            Content-type: multipart/mixed; boundary=BbC04y\r
            \r
            --BbC04y\r
            Content-disposition: attachment; filename="file1.txt"\r
            Content-Type: text/plain\r
            \r
            ... contents of file1.txt ...\r
            --BbC04y\r
            Content-disposition: attachment; filename="file2.gif"\r
            Content-type: image/gif\r
            Content-Transfer-Encoding: binary\r
            \r
            ...contents of file2.gif...\r
            --BbC04y--\r
            --AaB03x--""";

    final var fileItems = parseRequest(request.getBytes(StandardCharsets.US_ASCII), contentType);
    assertThat(fileItems).hasSize(3);
    final var item0 = fileItems.get(0);
    assertThat(item0.getName()).isEqualTo("field1");
    assertThat(item0.getOriginalFilename()).isNull();
    assertThat(new String(item0.getContentAsByteArray())).isEqualTo("Joe Blow");
    final var item1 = fileItems.get(1);
    assertThat(item1.getName()).isEqualTo("pics");
    assertThat(item1.getOriginalFilename()).isEqualTo("file1.txt");
    assertThat(new String(item1.getContentAsByteArray())).isEqualTo("... contents of file1.txt ...");
    final var item2 = fileItems.get(2);
    assertThat(item2.getName()).isEqualTo("pics");
    assertThat(item2.getOriginalFilename()).isEqualTo("file2.gif");
    assertThat(new String(item2.getContentAsByteArray())).isEqualTo("...contents of file2.gif...");
  }

  @Test
  void foldedHeaders() throws IOException {
    final var fileItems = parseRequest("-----1234\r\n" +
            "Content-Disposition: form-data; name=\"file\"; filename=\"foo.tab\"\r\n" +
            "Content-Type: text/whatever\r\n" +
            "\r\n" +
            "This is the content of the file\n" +
            "\r\n" +
            "-----1234\r\n" +
            "Content-Disposition: form-data; \r\n" +
            "\tname=\"field\"\r\n" +
            "\r\n" +
            "fieldValue\r\n" +
            "-----1234\r\n" +
            "Content-Disposition: form-data;\r\n" +
            "     name=\"multi\"\r\n" +
            "\r\n" +
            "value1\r\n" +
            "-----1234\r\n" +
            "Content-Disposition: form-data; name=\"multi\"\r\n" +
            "\r\n" +
            "value2\r\n" +
            "-----1234--\r\n");

    assertThat(fileItems).hasSize(4);

    final var file = fileItems.get(0);
    assertThat(file.getName()).isEqualTo("file");
    assertThat(file.isFormField()).isFalse();
    assertThat(file.getContentAsString()).isEqualTo("This is the content of the file\n");
    assertThat(file.getContentTypeAsString()).isEqualTo("text/whatever");
    assertThat(file.getOriginalFilename()).isEqualTo("foo.tab");

    final var field = fileItems.get(1);
    assertThat(field.getName()).isEqualTo("field");
    assertThat(field.isFormField()).isTrue();
    assertThat(field.getContentAsString()).isEqualTo("fieldValue");

    final var multi0 = fileItems.get(2);
    assertThat(multi0.getName()).isEqualTo("multi");
    assertThat(multi0.isFormField()).isTrue();
    assertThat(multi0.getContentAsString()).isEqualTo("value1");

    final var multi1 = fileItems.get(3);
    assertThat(multi1.getName()).isEqualTo("multi");
    assertThat(multi1.isFormField()).isTrue();
    assertThat(multi1.getContentAsString()).isEqualTo("value2");
  }

  /**
   * Internet Explorer 5 for the Mac has a bug where the carriage return is missing on any boundary line immediately preceding an input with type=image.
   * (type=submit does not have the bug.)
   */
  @Test
  void ie5macbug() throws IOException {
    final var fileItems = parseRequest(
            "-----1234\r\n" +
                    "Content-Disposition: form-data; name=\"field1\"\r\n" +
                    "\r\n" +
                    "fieldValue\r\n" +
                    "-----1234\n" + // NOTE \r missing
                    "Content-Disposition: form-data; name=\"submitName.x\"\r\n" +
                    "\r\n" +
                    "42\r\n" +
                    "-----1234\n" + // NOTE \r missing
                    "Content-Disposition: form-data; name=\"submitName.y\"\r\n" +
                    "\r\n" +
                    "21\r\n" +
                    "-----1234\r\n" +
                    "Content-Disposition: form-data; name=\"field2\"\r\n" +
                    "\r\n" +
                    "fieldValue2\r\n" +
                    "-----1234--\r\n");

    assertThat(fileItems).hasSize(4);

    final var field1 = fileItems.get(0);
    assertThat(field1.getName()).isEqualTo("field1");
    assertThat(field1.isFormField()).isTrue();
    assertThat(field1.getContentAsString()).isEqualTo("fieldValue");

    final var submitX = fileItems.get(1);
    assertThat(submitX.getName()).isEqualTo("submitName.x");
    assertThat(submitX.isFormField()).isTrue();
    assertThat(submitX.getContentAsString()).isEqualTo("42");

    final var submitY = fileItems.get(2);
    assertThat(submitY.getName()).isEqualTo("submitName.y");
    assertThat(submitY.isFormField()).isTrue();
    assertThat(submitY.getContentAsString()).isEqualTo("21");

    final var field2 = fileItems.get(3);
    assertThat(field2.getName()).isEqualTo("field2");
    assertThat(field2.isFormField()).isTrue();
    assertThat(field2.getContentAsString()).isEqualTo("fieldValue2");
  }

  /**
   * Test for multipart/mixed with no boundary defined
   */
  @Test
  void multipartMixedNoBoundary() {
    final var contentType = "multipart/form-data; boundary=AaB03x";
    final var request = """
            --AaB03x\r
            content-disposition: form-data; name="field1"\r
            \r
            Joe Blow\r
            --AaB03x\r
            content-disposition: form-data; name="pics"\r
            Content-type: multipart/mixed\r
            \r
            --BbC04y\r
            Content-disposition: attachment; filename="file1.txt"\r
            Content-Type: text/plain\r
            \r
            ... contents of file1.txt ...\r
            --BbC04y\r
            Content-disposition: attachment; filename="file2.gif"\r
            Content-type: image/gif\r
            Content-Transfer-Encoding: binary\r
            \r
            ...contents of file2.gif...\r
            --BbC04y--\r
            --AaB03x--""";
    assertThatThrownBy(() -> parseRequest(request.getBytes(StandardCharsets.US_ASCII), contentType))
            .isInstanceOf(MultipartException.class).hasCauseInstanceOf(MultipartBoundaryException.class);
  }

  @ParameterizedTest
  @ValueSource(strings = { "multipart/mixed", "multipart/related" })
  void retainsNamedAndUnnamedParts(String mediaType) throws IOException {
    var body = """
            --test\r
            Content-Type: application/json\r
            \r
            {}\r
            --test\r
            Content-Disposition: attachment; name="file"; filename="a.txt"\r
            \r
            hello\r
            --test--\r
            """;
    var parts = parse(body.getBytes(StandardCharsets.US_ASCII), mediaType + "; boundary=test").getParts();
    assertThat(parts.keySet()).containsExactly("", "file");
    assertThat(parts.getFirst("").getContentAsString()).isEqualTo("{}");
    assertThat(parts.getFirst("file").getOriginalFilename()).isEqualTo("a.txt");
  }

  /**
   * Test for multipart/related without any content-disposition Header.
   * This kind of Content-Type is commonly used by SOAP-Requests with Attachments (MTOM)
   */
  @Test
  void multipleRelated() throws Exception {
    final String soapEnvelope =
            "<soap:Envelope xmlns:soap=\"http://www.w3.org/2003/05/soap-envelope\">\r\n" +
                    "  <soap:Header></soap:Header>\r\n" +
                    "  <soap:Body>\r\n" +
                    "    <ns1:Test xmlns:ns1=\"http://www.test.org/some-test-namespace\">\r\n" +
                    "      <ns1:Attachment>\r\n" +
                    "        <xop:Include xmlns:xop=\"http://www.w3.org/2004/08/xop/include\"" +
                    " href=\"ref-to-attachment%40some.domain.org\"/>\r\n" +
                    "      </ns1:Attachment>\r\n" +
                    "    </ns1:Test>\r\n" +
                    "  </soap:Body>\r\n" +
                    "</soap:Envelope>";

    final String text =
            "-----1234\r\n" +
                    "content-type: application/xop+xml; type=\"application/soap+xml\"\r\n" +
                    "\r\n" +
                    soapEnvelope + "\r\n" +
                    "-----1234\r\n" +
                    "Content-type: text/plain\r\n" +
                    "content-id: <ref-to-attachment@some.domain.org>\r\n" +
                    "\r\n" +
                    "some text/plain content\r\n" +
                    "-----1234--\r\n";

    final var bytes = text.getBytes(StandardCharsets.US_ASCII);
    final var fileItems = parseRequest(bytes, "multipart/related; boundary=---1234;" +
            " type=\"application/xop+xml\"; start-info=\"application/soap+xml\"");
    assertThat(fileItems).hasSize(2);

    final var part1 = fileItems.get(0);
    assertThat(part1.getName()).isEmpty();
    assertThat(part1.isFormField()).isFalse();
    assertThat(part1.getContentAsString()).isEqualTo(soapEnvelope);

    final var part2 = fileItems.get(1);
    assertThat(part2.getName()).isEmpty();

    assertThat(part2.isFormField()).isFalse();
    assertThat(part2.getContentAsString()).isEqualTo("some text/plain content");
    assertThat(part2.getContentTypeAsString()).isEqualTo("text/plain");
    assertThat(part2.getOriginalFilename()).isNull();
  }

  //

  @Test
  void parseImpliedUtf8() throws Exception {
    // utf8 encoded form-data without explicit content-type encoding
    final var text = """
            -----1234\r
            Content-Disposition: form-data; name="utf8Html"\r
            \r
            Thís ís the coñteñt of the fíle
            \r
            -----1234--\r
            """;

    final var fileItems = parseRequest(text.getBytes(StandardCharsets.UTF_8));
    final var fileItem = fileItems.get(0);
    assertThat(fileItem.getContentAsString()).contains("coñteñt");
  }

  @Test
  void parseParameterMap() {
    final var text = """
            -----1234\r
            Content-Disposition: form-data; name="file"; filename="foo.tab"\r
            Content-Type: text/whatever\r
            \r
            This is the content of the file
            \r
            -----1234\r
            Content-Disposition: form-data; name="field"\r
            \r
            fieldValue\r
            -----1234\r
            Content-Disposition: form-data; name="multi"\r
            \r
            value1\r
            -----1234\r
            Content-Disposition: form-data; name="multi"\r
            \r
            value2\r
            -----1234--\r
            """;

    final var multipartRequest = parse(text);

    assertThat(multipartRequest.contains("file")).isTrue();
    assertThat(multipartRequest.getParts("file")).hasSize(1);

    assertThat(multipartRequest.contains("field")).isTrue();
    assertThat(multipartRequest.getParts("field")).hasSize(1);

    assertThat(multipartRequest.contains("multi")).isTrue();
    assertThat(multipartRequest.getParts("multi")).hasSize(2);
  }

  private void assertHeaders(final String[] headerNames, final String[] headerValues, final Part fileItems, final int index) {
    for (var i = 0; i < headerNames.length; i++) {
      final var value = fileItems.getHeader(headerNames[i]);
      if (i == index) {
        assertThat(value).isEqualTo(headerValues[i]);
      }
      else {
        assertThat(value).isNull();
      }
    }
  }

  public List<Part> parseRequest(final byte[] bytes) {
    return parseRequest(bytes, CONTENT_TYPE);
  }

  public List<Part> parseRequest(final byte[] bytes, final String contentType) {
    MockRequest request = new MockRequest("POST", "/part");
    MockServerHttpExchange context = new MockServerHttpExchange(request);
    request.setContentType(contentType);
    request.setContent(bytes);

    ArrayList<Part> res = new ArrayList<>();
    for (var entry : multipartParser.parseRequest(context).entrySet()) {
      res.addAll(entry.getValue());
    }
    return res;
  }

  public List<Part> parseRequest(final String content) {
    final byte[] bytes = content.getBytes(StandardCharsets.US_ASCII);
    return parseRequest(bytes, CONTENT_TYPE);
  }

  public MultipartRequest parse(final String content) {
    final byte[] bytes = content.getBytes(StandardCharsets.US_ASCII);
    return parse(bytes, CONTENT_TYPE);
  }

  public MultipartRequest parse(final byte[] bytes, final String contentType) {
    MockRequest request = new MockRequest("POST", "/part");
    MockServerHttpExchange context = new MockServerHttpExchange(request);
    request.setContentType(contentType);
    request.setContent(bytes);

    return multipartParser.parse(context);
  }
}
