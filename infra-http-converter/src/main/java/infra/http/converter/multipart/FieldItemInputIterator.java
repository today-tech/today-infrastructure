/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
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

package infra.http.converter.multipart;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.NoSuchElementException;

import infra.http.ContentDisposition;
import infra.http.HttpHeaders;
import infra.http.MediaType;
import infra.util.StreamUtils;

/**
 * @author <a href="https://github.com/TAKETODAY">海子 Yang</a>
 * @since 1.0
 */
class FieldItemInputIterator {

  /**
   * The multipart stream to process.
   */
  public final MultipartInput multiPartInput;

  /**
   * The notifier, which used for triggering the {@link ProgressListener}.
   */
  private final ProgressNotifier progressNotifier;

  /**
   * The boundary, which separates the various parts.
   */
  private final byte[] multipartBoundary;

  /**
   * The item, which we currently process.
   */
  private @Nullable FieldItemInput currentItem;

  /**
   * The current items field name.
   */
  private @Nullable String currentFieldName;

  /**
   * Whether we are currently skipping the preamble.
   */
  private boolean skipPreamble;

  /**
   * Whether the current item may still be read.
   */
  private boolean itemValid;

  /**
   * Whether we have seen the end of the file.
   */
  private boolean eof;

  /**
   * The media type of the multipart message.
   */
  private final MediaType contentType;

  private final boolean readingMessage;

  /**
   * Constructs a new instance.
   *
   * @param parser Main processor.
   * @param contentType The multipart media type.
   * @param contentLength The declared length of the body, if known.
   * @param inputStream The message body.
   * @param readingMessage Whether to read top-level message parts without request-specific handling.
   * @throws MultipartParseException An error occurred while parsing the request.
   * @throws IOException An I/O error occurred.
   */
  FieldItemInputIterator(MultipartDecoder parser, MediaType contentType, long contentLength,
          InputStream inputStream, boolean readingMessage) throws IOException {
    this.skipPreamble = true;
    this.contentType = contentType;
    this.readingMessage = readingMessage;
    this.progressNotifier = new ProgressNotifier(parser.getProgressListener(), contentLength);

    byte[] multipartBoundary = contentType.getBoundary(StandardCharsets.ISO_8859_1);
    if (multipartBoundary == null || multipartBoundary.length == 0) {
      if (readingMessage) {
        throw new MultipartBoundaryException("No multipart boundary found in Content-Type: " + contentType);
      }
      StreamUtils.closeQuietly(inputStream);
      throw new MultipartParseException("the request was rejected because no multipart boundary was found");
    }

    this.multipartBoundary = multipartBoundary;
    this.multiPartInput = new MultipartInput(inputStream, multipartBoundary, progressNotifier, parser);

    findNextItem();
  }

  /**
   * Tests whether another instance of {@link FieldItemInput} is available.
   *
   * @return True, if one or more additional file items are available, otherwise false.
   * @throws MultipartParseException Parsing or processing the file item failed.
   */
  public boolean hasNext() throws MultipartParseException, IOException {
    if (eof) {
      return false;
    }
    if (itemValid) {
      return true;
    }
    return findNextItem();
  }

  /**
   * Returns the next available {@link FieldItemInput}.
   *
   * @return FieldItemInput instance, which provides access to the next file item.
   * @throws NoSuchElementException No more items are available. Use {@link #hasNext()} to prevent this exception.
   * @throws MultipartParseException Parsing or processing the file item failed.
   */
  @SuppressWarnings("NullAway")
  public FieldItemInput next() throws IOException {
    if (eof || !itemValid && !hasNext()) {
      throw new NoSuchElementException();
    }
    itemValid = false;
    return currentItem;
  }

  /**
   * Finds the next item, if any.
   *
   * @return True, if a next item was found, otherwise false.
   */
  private boolean findNextItem() throws MultipartParseException, IOException {
    if (eof) {
      return false;
    }
    if (currentItem != null) {
      currentItem.close();
      currentItem = null;
    }
    final var input = multiPartInput;
    for (; ; ) {
      final boolean nextPart;
      if (skipPreamble) {
        nextPart = readingMessage ? input.readFirstBoundary() : input.skipPreamble();
        if (readingMessage) {
          skipPreamble = false;
        }
      }
      else {
        nextPart = input.readBoundary();
      }
      if (!nextPart) {
        if (currentFieldName == null) {
          // Outer multipart terminated -> No more data
          eof = true;
          return false;
        }
        // Inner multipart terminated -> Return to parsing the outer
        input.setBoundary(multipartBoundary);
        currentFieldName = null;
        continue;
      }
      final HttpHeaders headers = parseHeaders(input.readHeaders());
      MediaType subContentType = headers.getContentType();
      if (readingMessage || !MediaType.MULTIPART_FORM_DATA.equalsTypeAndSubtype(contentType)) {
        currentItem = messagePart(headers, subContentType);
        progressNotifier.onItem();
        itemValid = true;
        return true;
      }
      ContentDisposition contentDisposition = headers.getContentDisposition();
      if (currentFieldName == null) {
        // We're parsing the outer multipart
        final String fieldName = contentDisposition.getName();
        if (fieldName != null) {
          if (subContentType != null && subContentType.equalsTypeAndSubtype(MediaType.MULTIPART_MIXED)) {
            currentFieldName = fieldName;
            // Multiple files associated with this field name
            byte[] subBoundary = subContentType.getBoundary(StandardCharsets.ISO_8859_1);
            if (subBoundary == null || subBoundary.length == 0) {
              throw new MultipartBoundaryException("The request was rejected because no boundary token was defined for a multipart/mixed part");
            }
            input.setBoundary(subBoundary);
            skipPreamble = true;
            continue;
          }
          final String fileName = contentDisposition.getFilename();
          currentItem = new FieldItemInput(this, fileName, fieldName, subContentType, fileName == null, headers);
          progressNotifier.onItem();
          itemValid = true;
          return true;
        }
      }
      else {
        final String fileName = contentDisposition.getFilename();
        if (fileName != null) {
          currentItem = new FieldItemInput(this, fileName, currentFieldName, subContentType, false, headers);
          progressNotifier.onItem();
          itemValid = true;
          return true;
        }
      }
      input.discardBodyData();
    }
  }

  private FieldItemInput messagePart(HttpHeaders headers, @Nullable MediaType subContentType) {
    ContentDisposition disposition = headers.getContentDisposition();
    String fieldName = disposition.getName();
    if (fieldName == null && MediaType.MULTIPART_FORM_DATA.equalsTypeAndSubtype(contentType)) {
      throw new MalformedStreamException("Multipart form-data part is missing its name");
    }
    String filename = disposition.getFilename();
    boolean formField = fieldName != null && filename == null
            && (subContentType == null || MediaType.TEXT_PLAIN.equalsTypeAndSubtype(subContentType));
    return new FieldItemInput(this, filename, fieldName != null ? fieldName : "", subContentType, formField, headers);
  }

  /**
   * Parses the {@code header-part} and returns as key/value pairs.
   * <p>
   * If there are multiple headers of the same names, the name will map to a comma-separated list containing the values.
   * </p>
   *
   * @param headerPart The {@code header-part} of the current {@code encapsulation}.
   * @return A {@code Map} containing the parsed HTTP request headers.
   */
  private HttpHeaders parseHeaders(final String headerPart) {
    final int len = headerPart.length();
    final HttpHeaders headers = HttpHeaders.forWritable();
    int start = 0;
    for (; ; ) {
      var end = parseEndOfLine(headerPart, start);
      if (start == end) {
        break;
      }
      final StringBuilder header = new StringBuilder(headerPart.substring(start, end));
      start = end + 2;
      while (start < len) {
        var nonWs = start;
        while (nonWs < len) {
          final var c = headerPart.charAt(nonWs);
          if (c != ' ' && c != '\t') {
            break;
          }
          ++nonWs;
        }
        if (nonWs == start) {
          break;
        }
        // Continuation line found
        end = parseEndOfLine(headerPart, nonWs);
        header.append(' ').append(headerPart, nonWs, end);
        start = end + 2;
      }
      parseHeaderLine(headers, header.toString());
    }
    return headers;
  }

  /**
   * Skips bytes until the end of the current line.
   *
   * @param headerPart The headers, which are being parsed.
   * @param end Index of the last byte, which has yet been processed.
   * @return Index of the \r\n sequence, which indicates end of line.
   */
  private int parseEndOfLine(final String headerPart, final int end) {
    var index = end;
    for (; ; ) {
      final var offset = headerPart.indexOf('\r', index);
      if (offset == -1 || offset + 1 >= headerPart.length()) {
        throw new MalformedStreamException("Expected headers to be terminated by an empty line");
      }
      if (headerPart.charAt(offset + 1) == '\n') {
        return offset;
      }
      index = offset + 1;
    }
  }

  /**
   * Parses the next header line.
   *
   * @param headers String with all headers.
   * @param header Map where to store the current header.
   */
  private void parseHeaderLine(final HttpHeaders headers, final String header) {
    final var colonOffset = header.indexOf(':');
    if (colonOffset == -1) {
      // This header line is malformed, skip it.
      return;
    }
    final var headerName = header.substring(0, colonOffset).trim();
    final var headerValue = header.substring(colonOffset + 1).trim();
    headers.add(headerName, headerValue);
  }

}
