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

package infra.http.converter.multipart;

import org.jspecify.annotations.Nullable;

import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import infra.core.ResolvableType;
import infra.core.io.Resource;
import infra.http.ContentDisposition;
import infra.http.HttpEntity;
import infra.http.HttpHeaders;
import infra.http.HttpInputMessage;
import infra.http.HttpOutputMessage;
import infra.http.MediaType;
import infra.http.StreamingHttpOutputMessage;
import infra.http.converter.AbstractHttpMessageConverter;
import infra.http.converter.ByteArrayHttpMessageConverter;
import infra.http.converter.FormHttpMessageConverter;
import infra.http.converter.HttpMessageConverter;
import infra.http.converter.HttpMessageNotReadableException;
import infra.http.converter.HttpMessageNotWritableException;
import infra.http.converter.ResourceHttpMessageConverter;
import infra.http.converter.SmartHttpMessageConverter;
import infra.http.converter.StringHttpMessageConverter;
import infra.lang.Constant;
import infra.util.Assert;
import infra.util.CollectionUtils;
import infra.util.LinkedMultiValueMap;
import infra.util.MimeType;
import infra.util.MimeTypeUtils;
import infra.util.MultiValueMap;

/**
 * Read multipart HTTP messages as a {@code MultiValueMap<String, Part>} and
 * write a {@code MultiValueMap<String, ?>} using a converter for each part.
 * Supports multipart/form-data, multipart/mixed and multipart/related by default.
 * Unnamed mixed and related parts are grouped under the empty string.
 *
 * <p>For {@link MultipartInputMessage}, the message owns parsing, limits and cleanup.
 * For other inputs, parts remain readable after the response closes. Call
 * {@link MultipartUtils#cleanupParts(MultiValueMap)} to remove temporary files when finished.
 * To write a file, supply a {@link Resource}
 * or wrap it in an {@link HttpEntity} with custom part headers.
 *
 * @author Arjen Poutsma
 * @author Rossen Stoyanchev
 * @author Juergen Hoeller
 * @author Sam Brannen
 * @author <a href="https://github.com/TAKETODAY">Harry Yang</a>
 * @see FormHttpMessageConverter
 * @see MultiValueMap
 * @since 1.0
 */
public class MultipartHttpMessageConverter implements SmartHttpMessageConverter<MultiValueMap<String, ?>> {

  private final List<HttpMessageConverter<?>> partConverters = new ArrayList<>();

  private List<MediaType> supportedMediaTypes = CollectionUtils.newArrayList(
          MediaType.MULTIPART_FORM_DATA, MediaType.MULTIPART_MIXED, MediaType.MULTIPART_RELATED);

  private Charset charset = Constant.DEFAULT_CHARSET;

  private @Nullable Charset multipartCharset;

  private int maxInMemorySize = 256 * 1024;

  private int maxHeadersSize = 10 * 1024;

  private long maxDiskUsagePerPart = 1024 * 1024;

  private int maxParts = 50;

  /**
   * Create a converter with byte array, string and resource part writers.
   */
  public MultipartHttpMessageConverter() {
    this(List.of(new ByteArrayHttpMessageConverter(), new StringHttpMessageConverter(), new ResourceHttpMessageConverter()));
  }

  /**
   * Create a converter with the given part writers in selection order.
   */
  public MultipartHttpMessageConverter(Iterable<HttpMessageConverter<?>> converters) {
    Assert.notNull(converters, "converters is required");
    converters.forEach(this::addPartConverter);
    applyDefaultCharset();
  }

  /**
   * Set the list of {@link MediaType} objects supported by this converter.
   *
   * @see #addSupportedMediaTypes(MediaType...)
   * @see #getSupportedMediaTypes()
   */
  public void setSupportedMediaTypes(List<MediaType> supportedMediaTypes) {
    Assert.notNull(supportedMediaTypes, "supportedMediaTypes is required");
    // Ensure internal list is mutable.
    this.supportedMediaTypes = new ArrayList<>(supportedMediaTypes);
  }

  /**
   * Add {@link MediaType} objects to be supported by this converter.
   * <p>The supplied {@code MediaType} objects will be appended to the list
   * of {@linkplain #getSupportedMediaTypes() supported MediaType objects}.
   *
   * @param supportedMediaTypes a var-args list of {@code MediaType} objects to add
   * @see #setSupportedMediaTypes(List)
   */
  public void addSupportedMediaTypes(MediaType... supportedMediaTypes) {
    Assert.notNull(supportedMediaTypes, "supportedMediaTypes is required");
    Assert.noNullElements(supportedMediaTypes, "'supportedMediaTypes' must not contain null elements");
    Collections.addAll(this.supportedMediaTypes, supportedMediaTypes);
  }

  /**
   * {@inheritDoc}
   *
   * @see #setSupportedMediaTypes(List)
   * @see #addSupportedMediaTypes(MediaType...)
   */
  @Override
  public List<MediaType> getSupportedMediaTypes() {
    return this.supportedMediaTypes;
  }

  /**
   * Set the message body converters to use. These converters are used to
   * convert objects to MIME parts.
   */
  public void setPartConverters(List<HttpMessageConverter<?>> partConverters) {
    Assert.notEmpty(partConverters, "'partConverters' must not be empty");
    var converters = List.copyOf(partConverters);
    this.partConverters.clear();
    this.partConverters.addAll(converters);
  }

  /**
   * Return the {@linkplain #setPartConverters configured converters} for MIME
   * parts.
   */
  public List<HttpMessageConverter<?>> getPartConverters() {
    return this.partConverters;
  }

  /**
   * Add a message body converter. Such a converter is used to convert objects
   * to MIME parts.
   */
  public void addPartConverter(HttpMessageConverter<?> partConverter) {
    Assert.notNull(partConverter, "partConverter is required");
    this.partConverters.add(partConverter);
  }

  /**
   * Set the default character set to use for reading and writing form data when
   * the request or response {@code Content-Type} header does not explicitly
   * specify it.
   * <p>This is also used as the default charset for the conversion
   * of text bodies in a multipart request.
   * <p>This is also used for part headers including
   * {@code Content-Disposition} (and its filename parameter) unless (the mutually
   * exclusive) {@link #setMultipartCharset multipartCharset} is also set, in
   * which case part headers are encoded as ASCII and <i>filename</i> is encoded
   * with the {@code encoded-word} syntax from RFC 2047.
   * <p>By default this is set to "UTF-8".
   */
  public void setCharset(@Nullable Charset charset) {
    if (charset != this.charset) {
      this.charset = (charset != null ? charset : Constant.DEFAULT_CHARSET);
      applyDefaultCharset();
    }
  }

  /**
   * Apply the configured charset as a default to registered part converters.
   */
  private void applyDefaultCharset() {
    for (HttpMessageConverter<?> candidate : this.partConverters) {
      if (candidate instanceof AbstractHttpMessageConverter<?> converter
              && converter.getDefaultCharset() != null) {
        // Only override default charset if the converter operates with a charset to begin with...
        converter.setDefaultCharset(this.charset);
      }
    }
  }

  /**
   * Set the character set to use when writing multipart data to encode file
   * names. Encoding is based on the {@code encoded-word} syntax defined in
   * RFC 2047 and relies on {@code MimeUtility} from {@code javax.mail}.
   * <p>by default part headers, including {@code Content-Disposition}
   * (and its filename parameter) will be encoded based on the setting of
   * {@link #setCharset(Charset)} or {@code UTF-8} by default.
   *
   * @see <a href="https://en.wikipedia.org/wiki/MIME#Encoded-Word">Encoded-Word</a>
   */
  public void setMultipartCharset(Charset charset) {
    this.multipartCharset = charset;
  }

  /**
   * Set the maximum number of bytes per part header section (default 10 KiB).
   * Use -1 for no limit.
   */
  public void setMaxHeadersSize(int maxHeadersSize) {
    Assert.isTrue(maxHeadersSize >= -1, "maxHeadersSize must be -1 or greater");
    this.maxHeadersSize = maxHeadersSize;
  }

  /**
   * Set the bytes retained in memory per part (default 256 KiB). Larger file
   * parts spill to disk and larger form fields are rejected. Use -1 to keep
   * all content in memory without a limit.
   */
  public void setMaxInMemorySize(int maxInMemorySize) {
    Assert.isTrue(maxInMemorySize >= -1, "maxInMemorySize must be -1 or greater");
    this.maxInMemorySize = maxInMemorySize;
  }

  /**
   * Limit each disk-backed part to the given number of bytes (default 1 MiB).
   * Use -1 for no limit. This limit does not apply to in-memory parts.
   */
  public void setMaxDiskUsagePerPart(long maxDiskUsagePerPart) {
    Assert.isTrue(maxDiskUsagePerPart >= -1, "maxDiskUsagePerPart must be -1 or greater");
    this.maxDiskUsagePerPart = maxDiskUsagePerPart;
  }

  /**
   * Set the maximum number of parts per message (default 50), counting
   * repeated names separately. Use -1 for no limit.
   */
  public void setMaxParts(int maxParts) {
    Assert.isTrue(maxParts >= -1, "maxParts must be -1 or greater");
    this.maxParts = maxParts;
  }

  @Override
  public boolean canRead(ResolvableType type, @Nullable MediaType mediaType) {
    Class<?> target = type.toClass();
    if (!MultiValueMap.class.isAssignableFrom(target) || !target.isAssignableFrom(LinkedMultiValueMap.class)) {
      return false;
    }
    ResolvableType mapType = type.as(MultiValueMap.class);
    Class<?> keyType = mapType.getGeneric(0).resolve();
    Class<?> valueType = mapType.getGeneric(1).resolve();
    return (keyType == null || keyType == String.class)
            && (valueType == null || valueType == Part.class)
            && (mediaType == null || this.supportedMediaTypes.stream().anyMatch(candidate -> candidate.includes(mediaType)));
  }

  @Override
  public MultiValueMap<String, Part> read(ResolvableType type, HttpInputMessage message, @Nullable Map<String, Object> hints) throws IOException {
    if (message instanceof MultipartInputMessage multipart) {
      return multipart.getMultipartParts();
    }
    try {
      MediaType contentType = message.getContentType();
      Charset charset = contentType != null ? contentType.getCharset() : null;
      var decoder = new MultipartDecoder(charset != null ? charset : this.charset, this.maxHeadersSize,
              this.maxInMemorySize, this.maxDiskUsagePerPart, this.maxParts);
      return decoder.parseMessage(message);
    }
    catch (MultipartParseException | IllegalArgumentException ex) {
      throw new HttpMessageNotReadableException("Failed to read multipart content: " + ex.getMessage(), ex, message);
    }
  }

  @Override
  public boolean canWrite(ResolvableType type, Class<?> valueClass, @Nullable MediaType mediaType) {
    return MultiValueMap.class.isAssignableFrom(valueClass) && (mediaType == null || MediaType.ALL.equals(mediaType)
            || this.supportedMediaTypes.stream().anyMatch(candidate -> candidate.isCompatibleWith(mediaType)));
  }

  @Override
  public void write(MultiValueMap<String, ?> parts, ResolvableType type, @Nullable MediaType contentType,
          HttpOutputMessage outputMessage, @Nullable Map<String, Object> hints) throws IOException {
    if (contentType == null || !contentType.isConcrete()) {
      contentType = MediaType.MULTIPART_FORM_DATA;
    }

    LinkedHashMap<String, String> parameters = new LinkedHashMap<>(contentType.getParameters().size() + 2);
    parameters.putAll(contentType.getParameters());

    if (!isFilenameCharsetSet()
            && !this.charset.equals(StandardCharsets.UTF_8)
            && !this.charset.equals(StandardCharsets.US_ASCII)) {
      parameters.put(MimeType.PARAM_CHARSET, this.charset.name());
    }

    byte[] boundary = generateMultipartBoundary();
    parameters.put(HttpHeaders.BOUNDARY, new String(boundary, StandardCharsets.US_ASCII));

    // Add parameters to output content type
    contentType = new MediaType(contentType, parameters);
    outputMessage.setContentType(contentType);

    if (outputMessage instanceof StreamingHttpOutputMessage streaming) {
      boolean repeatable = canWriteRepeatedly(parts, contentType);
      streaming.setBody(new StreamingHttpOutputMessage.Body() {
        @Override
        public void writeTo(OutputStream outputStream) throws IOException {
          MultipartHttpMessageConverter.this.writeParts(outputStream, parts, boundary);
          writeEnd(outputStream, boundary);
        }

        @Override
        public boolean repeatable() {
          return repeatable;
        }
      });
    }
    else {
      writeParts(outputMessage.getBody(), parts, boundary);
      writeEnd(outputMessage.getBody(), boundary);
    }
  }

  @Override
  public boolean canWriteRepeatedly(MultiValueMap<String, ?> map, @Nullable MediaType contentType) {
    return map.entrySet().stream().allMatch(e -> e.getValue().stream().filter(Objects::nonNull).allMatch(part -> {
      HttpHeaders headers = null;
      Object body = part;
      if (part instanceof HttpEntity<?> entity) {
        headers = entity.getHeaders();
        body = entity.getBody();
        Assert.state(body != null, "Empty body for part '" + e.getKey() + "': " + part);
      }
      MediaType partType = headers != null ? headers.getContentType() : null;
      HttpMessageConverter<Object> converter = findConverterFor(body, partType);
      return converter != null && converter.canWriteRepeatedly(body, partType);
    }));
  }

  @SuppressWarnings("unchecked")
  private @Nullable HttpMessageConverter<Object> findConverterFor(Object body, @Nullable MediaType contentType) {
    Class<?> partType = body.getClass();
    for (HttpMessageConverter<?> converter : this.partConverters) {
      if (converter.canWrite(partType, contentType)) {
        return (HttpMessageConverter<Object>) converter;
      }
    }
    return null;
  }

  /**
   * When {@link #setMultipartCharset(Charset)} is configured (i.e. RFC 2047,
   * {@code encoded-word} syntax) we need to use ASCII for part headers, or
   * otherwise we encode directly using the configured {@link #setCharset(Charset)}.
   */
  private boolean isFilenameCharsetSet() {
    return this.multipartCharset != null;
  }

  private void writeParts(OutputStream os, MultiValueMap<String, ?> parts, byte[] boundary) throws IOException {
    for (var entry : parts.entrySet()) {
      String name = entry.getKey();
      for (Object part : entry.getValue()) {
        if (part != null) {
          writeBoundary(os, boundary);
          writePart(name, getHttpEntity(part), os);
          writeNewLine(os);
        }
      }
    }
  }

  private void writePart(String name, HttpEntity<?> partEntity, OutputStream os) throws IOException {
    Object partBody = partEntity.getBody();
    if (partBody == null) {
      throw new IllegalStateException("Empty body for part '%s': %s".formatted(name, partEntity));
    }
    HttpHeaders partHeaders = partEntity.headers();
    MediaType partContentType = partHeaders.getContentType();
    HttpMessageConverter<Object> converter = findConverterFor(partBody, partContentType);
    if (converter != null) {
      Charset charset = isFilenameCharsetSet() ? StandardCharsets.US_ASCII : this.charset;
      HttpOutputMessage multipartMessage = new MultipartHttpOutputMessage(os, charset);
      String filename = getFilename(partBody);
      ContentDisposition.Builder cd = ContentDisposition.formData().name(name);
      if (filename != null) {
        cd.filename(filename, this.multipartCharset);
      }
      multipartMessage.getHeaders().setContentDisposition(cd);
      if (!partHeaders.isEmpty()) {
        multipartMessage.setHeaders(partHeaders);
      }
      converter.write(partBody, partContentType, multipartMessage);
      return;
    }
    throw new HttpMessageNotWritableException("Could not write request: no suitable HttpMessageConverter found for request type [%s]"
            .formatted(partBody.getClass().getName()));
  }

  /**
   * Generate a multipart boundary.
   * <p>This implementation delegates to
   * {@link MimeTypeUtils#generateMultipartBoundary()}.
   */
  protected byte[] generateMultipartBoundary() {
    return MimeTypeUtils.generateMultipartBoundary();
  }

  /**
   * Return an {@link HttpEntity} for the given part Object.
   *
   * @param part the part to return an {@link HttpEntity} for
   * @return the part Object itself it is an {@link HttpEntity},
   * or a newly built {@link HttpEntity} wrapper for that part
   */
  protected HttpEntity<?> getHttpEntity(Object part) {
    return part instanceof HttpEntity<?> httpEntity ? httpEntity : new HttpEntity<>(part);
  }

  /**
   * Return the filename of the given multipart part. This value will be used for the
   * {@code Content-Disposition} header.
   * <p>The default implementation returns {@link Resource#getName()} if the part is a
   * {@code Resource}, and {@code null} in other cases. Can be overridden in subclasses.
   *
   * @param part the part to determine the file name for
   * @return the filename, or {@code null} if not known
   */
  protected @Nullable String getFilename(Object part) {
    if (part instanceof Resource resource) {
      return resource.getName();
    }
    else {
      return null;
    }
  }

  private void writeBoundary(OutputStream os, byte[] boundary) throws IOException {
    os.write('-');
    os.write('-');
    os.write(boundary);
    writeNewLine(os);
  }

  private static void writeEnd(OutputStream os, byte[] boundary) throws IOException {
    os.write('-');
    os.write('-');
    os.write(boundary);
    os.write('-');
    os.write('-');
    writeNewLine(os);
  }

  private static void writeNewLine(OutputStream os) throws IOException {
    os.write('\r');
    os.write('\n');
  }

  /**
   * Implementation of {@link infra.http.HttpOutputMessage} used
   * to write a MIME multipart.
   */
  private static class MultipartHttpOutputMessage implements HttpOutputMessage {

    private final Charset charset;

    private final OutputStream outputStream;

    public final HttpHeaders headers = HttpHeaders.forWritable();

    private boolean headersWritten = false;

    public MultipartHttpOutputMessage(OutputStream outputStream, Charset charset) {
      this.outputStream = new MultipartOutputStream(outputStream);
      this.charset = charset;
    }

    @Override
    public HttpHeaders getHeaders() {
      return this.headersWritten ? headers.asReadOnly() : this.headers;
    }

    @Override
    public OutputStream getBody() throws IOException {
      writeHeaders();
      return this.outputStream;
    }

    private void writeHeaders() throws IOException {
      if (!this.headersWritten) {
        for (Map.Entry<String, List<String>> entry : this.headers.entries()) {
          byte[] headerName = getBytes(entry.getKey());
          for (String headerValueString : entry.getValue()) {
            byte[] headerValue = getBytes(headerValueString);
            this.outputStream.write(headerName);
            this.outputStream.write(':');
            this.outputStream.write(' ');
            this.outputStream.write(headerValue);
            writeNewLine(this.outputStream);
          }
        }
        writeNewLine(this.outputStream);
        this.headersWritten = true;
      }
    }

    private byte[] getBytes(String name) {
      return name.getBytes(this.charset);
    }

  }

  /**
   * OutputStream that neither flushes nor closes.
   */
  private static class MultipartOutputStream extends FilterOutputStream {

    public MultipartOutputStream(OutputStream out) {
      super(out);
    }

    @Override
    public void write(byte[] b, int off, int let) throws IOException {
      this.out.write(b, off, let);
    }

    @Override
    public void flush() {
    }

    @Override
    public void close() {
    }
  }

}
