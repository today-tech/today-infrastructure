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

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import infra.core.ApplicationTemp;
import infra.http.HttpInputMessage;
import infra.http.MediaType;
import infra.util.Assert;
import infra.util.MultiValueMap;
import infra.util.StreamUtils;

/**
 * Streaming parser shared by multipart HTTP message conversion and multipart
 * request handling. Configure the parser before using it across threads.
 *
 * @author <a href="https://github.com/TAKETODAY">海子 Yang</a>
 * @since 1.0
 */
public class MultipartDecoder {

  /**
   * The default threshold in bytes above which uploads will be stored on disk.
   */
  public static final int DEFAULT_THRESHOLD = 10_240;

  /**
   * The default length of the buffer used for processing a request.
   */
  static final int DEFAULT_BUF_SIZE = 4096;

  private long maxDiskUsagePerPart = -1;

  /**
   * The maximum permitted number of fields in a single request.
   */
  private int maxFields = 128;

  /**
   * The maximum permitted size of the headers provided with a single part in bytes.
   */
  private int maxHeaderSize = MultipartInput.DEFAULT_PART_HEADER_SIZE_MAX;

  /**
   * The threshold above which field will be stored on disk.
   */
  private long threshold = DEFAULT_THRESHOLD;

  /**
   * The directory in which uploaded files will be stored, if stored on disk.
   */
  private @Nullable Path tempRepository;

  /**
   * Default content Charset to be used when no explicit Charset parameter is provided by the sender.
   */
  private Charset defaultCharset = StandardCharsets.UTF_8;

  /**
   * The progress listener.
   */
  private ProgressListener progressListener = ProgressListener.NOP;

  private boolean deleteOnExit;

  /**
   * The length of the buffer used for processing the request.
   */
  private int parsingBufferSize = DEFAULT_BUF_SIZE;

  /**
   * Create a decoder with the default upload settings for a server adapter.
   */
  protected MultipartDecoder() {
  }

  MultipartDecoder(Charset charset, int maxHeadersSize, int maxInMemorySize, long maxDiskUsagePerPart, int maxParts) {
    this.defaultCharset = charset;
    this.maxHeaderSize = maxHeadersSize;
    // DeferrableStream spills at the threshold. The memory limit itself is inclusive.
    this.threshold = maxInMemorySize == -1 ? Long.MAX_VALUE : (long) maxInMemorySize + 1;
    this.maxDiskUsagePerPart = maxDiskUsagePerPart;
    this.maxFields = maxParts;
  }

  /**
   * Sets the maximum number of fields allowed per request.
   *
   * @param maxFields the maximum number of fields allowed per request.
   */
  public void setMaxFields(final int maxFields) {
    Assert.isTrue(maxFields > 0, "Maximum number of fields must be greater than 0");
    this.maxFields = maxFields;
  }

  /**
   * Sets the per part size limit for headers.
   *
   * @param maxHeaderSize The maximum size of the headers in bytes.
   */
  public void setMaxHeaderSize(final int maxHeaderSize) {
    this.maxHeaderSize = maxHeaderSize;
  }

  /**
   * Sets the progress listener.
   *
   * @param listener The progress listener, if any. Defaults to null.
   */
  public void setProgressListener(final @Nullable ProgressListener listener) {
    this.progressListener = listener != null ? listener : ProgressListener.NOP;
  }

  /**
   * Sets the threshold. The uploaded data is typically kept in memory, until
   * a certain number of bytes (the threshold) is reached. At this point, the
   * incoming data is transferred to a temporary file, and the in-memory data
   * is removed.
   *
   * @param threshold The threshold, which is being used.
   */
  public void setThreshold(long threshold) {
    Assert.isTrue(threshold >= 0, "Threshold must be greater than or equal to 0");
    this.threshold = threshold;
  }

  /**
   * Sets the directory in which uploaded fields will be stored, if stored on disk.
   *
   * @param tempRepository The directory path where temporary fields should be stored.
   */
  public void setTempRepository(Path tempRepository) {
    Assert.notNull(tempRepository, "tempRepository is required");
    this.tempRepository = tempRepository;
  }

  /**
   * Sets the default character encoding to be used when no explicit
   * character encoding is provided by the sender.
   *
   * @param defaultCharset The default character encoding to be used
   */
  public void setDefaultCharset(Charset defaultCharset) {
    Assert.notNull(defaultCharset, "defaultCharset is required");
    this.defaultCharset = defaultCharset;
  }

  /**
   * Sets whether temporary files should be deleted on JVM exit.
   *
   * @param deleteOnExit Whether to delete temporary files on JVM exit
   */
  public void setDeleteOnExit(boolean deleteOnExit) {
    this.deleteOnExit = deleteOnExit;
  }

  /**
   * Sets the size of the buffer used for parsing multipart requests.
   *
   * <p>'parsingBufferSize' must be greater than 512 bytes
   *
   * @param parsingBufferSize The size of the buffer in bytes
   * @see MultipartInput
   */
  public void setParsingBufferSize(int parsingBufferSize) {
    Assert.isTrue(parsingBufferSize > 512, "parsingBufferSize must be greater than 512 bytes");
    this.parsingBufferSize = parsingBufferSize;
  }

  /**
   * Gets the size threshold beyond which files are written directly to disk.
   * The default value is {@value #DEFAULT_THRESHOLD} bytes.
   *
   * @return The size threshold in bytes.
   */
  public long getThreshold() {
    return threshold;
  }

  /**
   * Determines whether temporary files should be deleted on JVM exit.
   *
   * @return {@code true} if temporary files should be deleted on JVM exit,
   * {@code false} otherwise
   */
  public boolean isDeleteOnExit() {
    return deleteOnExit;
  }

  /**
   * Gets the directory in which uploaded files will be stored, if stored on disk.
   *
   * @return The directory path where temporary files are stored.
   */
  public Path getTempRepository() {
    return this.tempRepository != null ? this.tempRepository : ApplicationTemp.createDirectory("upload");
  }

  /**
   * Gets the default character encoding to be used when no explicit
   * character encoding is provided by the sender.
   *
   * @return The default character encoding
   */
  public Charset getDefaultCharset() {
    return defaultCharset;
  }

  /**
   * Gets the size of the buffer used for parsing multipart requests.
   *
   * @return The size of the buffer in bytes
   */
  public int getParsingBufferSize() {
    return parsingBufferSize;
  }

  /**
   * Gets the maximum number of files allowed in a single request.
   *
   * @return The maximum number of files allowed in a single request.
   */
  public int getMaxFields() {
    return maxFields;
  }

  /**
   * Gets the per part size limit for headers.
   *
   * @return The maximum size of the headers for a single part in bytes.
   */
  public int getMaxHeaderSize() {
    return maxHeaderSize;
  }

  /**
   * Gets the progress listener.
   *
   * @return The progress listener, if any, or null.
   */
  public @Nullable ProgressListener getProgressListener() {
    return progressListener;
  }

  /**
   * Read uploaded form fields and files, flattening nested multipart/mixed
   * uploads under the name of the enclosing form field.
   *
   * @param contentType the request content type including the boundary
   * @param contentLength the request length, or -1 if unknown
   * @param body the multipart request body
   * @return the uploaded parts grouped by name
   */
  protected MultiValueMap<String, Part> parseRequestParts(MediaType contentType, long contentLength, InputStream body) throws IOException {
    return parseParts(contentType, contentLength, body, false);
  }

  /**
   * Read multipart content from an HTTP message, retaining each part independently
   * of the message body stream. Call {@link Part#cleanup()} on the returned parts
   * to remove any temporary files. The caller owns the message body stream.
   * <p>Nested multipart content is returned as a single part.
   *
   * @param message the message containing the multipart content
   * @return the decoded parts, grouped by name in encounter order
   * @throws IOException if reading the body fails
   * @throws MultipartParseException if the body does not contain valid multipart content
   */
  MultiValueMap<String, Part> parseMessage(HttpInputMessage message) throws IOException {
    MediaType contentType = message.getContentType();
    if (contentType == null || !contentType.isMultipartType()) {
      throw new MultipartParseException("Expected a multipart Content-Type, got " + contentType);
    }
    return parseParts(contentType, message.getContentLength(), message.getBody(), true);
  }

  private MultiValueMap<String, Part> parseParts(MediaType contentType, long contentLength,
          InputStream body, boolean readingMessage) throws IOException {
    MultiValueMap<String, Part> parts = MultiValueMap.forLinkedHashMap();
    try {
      final byte[] buffer = new byte[StreamUtils.BUFFER_SIZE];
      var itemIterator = new FieldItemInputIterator(this, contentType, contentLength, body, readingMessage);
      int count = 0;
      while (itemIterator.hasNext()) {
        FieldItemInput field = itemIterator.next();
        if (++count > this.maxFields && this.maxFields != -1) {
          throw new MultipartFieldCountLimitException("Maximum part count %d exceeded".formatted(this.maxFields),
                  this.maxFields, count);
        }

        DefaultPart part = new DefaultPart(field.fieldName, field.contentType,
                field.headers, field.formField, field.filename, this);
        parts.add(part.getName(), part);

        // The iterator closes a part stream before advancing; closing it early would drain it.
        try (OutputStream out = part.getOutputStream()) {
          InputStream in = field.getInputStream();
          if (readingMessage) {
            copyMessagePart(in, out, buffer, field.formField);
          }
          else {
            StreamUtils.copy(in, out, buffer);
          }
        }
      }
      return parts;
    }
    catch (IOException | RuntimeException | Error ex) {
      for (var values : parts.values()) {
        for (Part part : values) {
          try {
            part.cleanup();
          }
          catch (IOException | RuntimeException cleanupFailure) {
            ex.addSuppressed(cleanupFailure);
          }
        }
      }
      throw ex;
    }
  }

  private void copyMessagePart(InputStream in, OutputStream out, byte[] buffer, boolean formField) throws IOException {
    long size = 0;
    int bytesRead;
    while ((bytesRead = in.read(buffer)) != -1) {
      size += bytesRead;
      if (size >= this.threshold) {
        if (formField) {
          throw new MultipartSizeException("Form field exceeds the in-memory limit of %d bytes".formatted(this.threshold - 1),
                  this.threshold - 1, size);
        }
        if (this.maxDiskUsagePerPart != -1 && size > this.maxDiskUsagePerPart) {
          throw new MultipartSizeException("Multipart part exceeds the disk limit of %d bytes".formatted(this.maxDiskUsagePerPart),
                  this.maxDiskUsagePerPart, size);
        }
      }
      out.write(buffer, 0, bytesRead);
    }
  }

}
