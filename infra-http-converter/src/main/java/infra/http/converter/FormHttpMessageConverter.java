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

package infra.http.converter;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.Charset;
import java.util.List;
import java.util.Map;

import infra.core.ResolvableType;
import infra.http.HttpInputMessage;
import infra.http.HttpOutputMessage;
import infra.http.MediaType;
import infra.http.StreamingHttpOutputMessage;
import infra.http.converter.multipart.MultipartHttpMessageConverter;
import infra.lang.Constant;
import infra.util.Assert;
import infra.util.CollectionUtils;
import infra.util.LinkedMultiValueMap;
import infra.util.MultiValueMap;
import infra.util.StreamUtils;
import infra.util.StringUtils;

/**
 * Read and write {@code application/x-www-form-urlencoded} forms as a
 * {@link Map} or {@link MultiValueMap}. Reading into a plain map retains
 * only the first value for each name.
 *
 * @author Arjen Poutsma
 * @author Rossen Stoyanchev
 * @author Juergen Hoeller
 * @author Sam Brannen
 * @author <a href="https://github.com/TAKETODAY">Harry Yang</a>
 * @see MultipartHttpMessageConverter
 * @see MultiValueMap
 * @since 1.0
 */
public class FormHttpMessageConverter implements SmartHttpMessageConverter<Object> {

  private Charset charset = Constant.DEFAULT_CHARSET;

  @Override
  public List<MediaType> getSupportedMediaTypes() {
    return List.of(MediaType.APPLICATION_FORM_URLENCODED);
  }

  /**
   * Set the default charset for forms without an explicit charset (UTF-8 by default).
   */
  public void setCharset(@Nullable Charset charset) {
    this.charset = charset != null ? charset : Constant.DEFAULT_CHARSET;
  }

  @Override
  public boolean canRead(ResolvableType type, @Nullable MediaType mediaType) {
    return canConvert(type.toClass(), mediaType);
  }

  @Override
  public boolean canWrite(ResolvableType type, Class<?> valueClass, @Nullable MediaType mediaType) {
    return canConvert(valueClass, mediaType);
  }

  private boolean canConvert(Class<?> type, @Nullable MediaType mediaType) {
    return Map.class.isAssignableFrom(type) && MediaType.APPLICATION_FORM_URLENCODED.includes(mediaType);
  }

  @Override
  public Map<String, ?> read(ResolvableType type, HttpInputMessage message, @Nullable Map<String, Object> hints) throws IOException {
    return read(type.toClass(), message);
  }

  @Override
  public Map<String, ?> read(@Nullable Class<?> clazz, HttpInputMessage inputMessage) throws IOException, HttpMessageNotReadableException {
    MultiValueMap<String, String> result = readForm(inputMessage);
    return clazz == null || MultiValueMap.class.isAssignableFrom(clazz) ? result : result.asSingleValueMap();
  }

  /**
   * Read a URL-encoded form, preserving all values for each field.
   *
   * @param inputMessage the message containing the form body
   * @return the decoded form fields
   * @throws IOException if reading the body fails
   * @throws HttpMessageNotReadableException if the form payload cannot be decoded
   */
  public MultiValueMap<String, String> readForm(HttpInputMessage inputMessage) throws IOException, HttpMessageNotReadableException {
    MediaType contentType = inputMessage.getContentType();

    Charset charset = null;
    if (contentType != null) {
      charset = contentType.getCharset();
    }

    if (charset == null) {
      charset = this.charset;
    }

    String body = StreamUtils.copyToString(inputMessage.getBody(), charset);

    String[] pairs = StringUtils.tokenizeToStringArray(body, "&");
    LinkedMultiValueMap<String, String> result = MultiValueMap.forLinkedHashMap(pairs.length);
    try {
      for (String pair : pairs) {
        int idx = pair.indexOf('=');
        if (idx == -1) {
          result.add(URLDecoder.decode(pair, charset), null);
        }
        else {
          String name = URLDecoder.decode(pair.substring(0, idx), charset);
          String value = URLDecoder.decode(pair.substring(idx + 1), charset);
          result.add(name, value);
        }
      }
      return result;
    }
    catch (IllegalArgumentException ex) {
      throw new HttpMessageNotReadableException("Could not decode HTTP form payload", ex, inputMessage);
    }
  }

  @Override
  @SuppressWarnings("unchecked")
  public void write(Object data, ResolvableType type, @Nullable MediaType contentType,
          HttpOutputMessage outputMessage, @Nullable Map<String, Object> hints) throws IOException {
    Assert.isInstanceOf(Map.class, data, "data must be of type Map or MultiValueMap");
    Map<String, ?> formData = (Map<String, ?>) data;
    contentType = getFormContentType(contentType);
    outputMessage.setContentType(contentType);

    Charset charset = contentType.getCharset();
    if (charset == null) {
      charset = this.charset;
    }

    String serialized = formData instanceof MultiValueMap<?, ?>
            ? serializeForm((MultiValueMap<String, ?>) formData, charset)
            : serializeForm(formData, charset);
    byte[] bytes = serialized.getBytes(charset);
    outputMessage.setContentLength(bytes.length);

    StreamingHttpOutputMessage.writeBody(outputMessage, bytes);
  }

  /**
   * Return the content type used to write forms, given the preferred content type.
   * By default, this method returns the given content type, but adds the
   * {@linkplain #setCharset(Charset) charset} if it does not have one.
   * If {@code contentType} is {@code null}, {@code application/x-www-form-urlencoded}
   * is returned.
   * <p>Subclasses can override this method to change this behavior.
   *
   * @param contentType the preferred content type (can be {@code null})
   * @return the content type to be used
   */
  protected MediaType getFormContentType(@Nullable MediaType contentType) {
    if (contentType == null) {
      return MediaType.APPLICATION_FORM_URLENCODED;
    }
    // Some servers don't handle charset parameter and spec is unclear,
    // Add it only if it is not DEFAULT_CHARSET.
    if (contentType.getCharset() == null && charset != Constant.DEFAULT_CHARSET) {
      return contentType.withCharset(charset);
    }
    return contentType;
  }

  /**
   * Serialize a single-value form as a URL-encoded string.
   * <p>Non-null values are converted with {@link String#valueOf(Object)}.
   *
   * @param formData the form names and values
   * @param charset the character set to use for encoding
   * @return the URL-encoded form
   */
  protected String serializeForm(Map<String, ?> formData, Charset charset) {
    StringBuilder builder = new StringBuilder();
    for (Map.Entry<String, ?> entry : formData.entrySet()) {
      String name = entry.getKey();
      Object value = entry.getValue();
      if (name == null) {
        Assert.isTrue(value == null || "".equals(value), "Null name in form data: " + formData);
        continue;
      }
      serializeValue(builder, name, value, charset);
    }
    return builder.toString();
  }

  /**
   * Serialize a multi-value form as a URL-encoded string.
   * <p>Non-null values are converted with {@link String#valueOf(Object)}.
   *
   * @param formData the form names and values
   * @param charset the character set to use for encoding
   * @return the URL-encoded form
   */
  protected String serializeForm(MultiValueMap<String, ?> formData, Charset charset) {
    StringBuilder builder = new StringBuilder();

    for (var entry : formData.entrySet()) {
      String name = entry.getKey();
      List<?> values = entry.getValue();
      if (name == null) {
        if (CollectionUtils.isNotEmpty(values)) {
          throw new IllegalArgumentException("Null name in form data: " + formData);
        }
        continue;
      }
      for (Object value : values) {
        serializeValue(builder, name, value, charset);
      }
    }

    return builder.toString();
  }

  private void serializeValue(StringBuilder builder, String name, @Nullable Object value, Charset charset) {
    if (!builder.isEmpty()) {
      builder.append('&');
    }
    builder.append(URLEncoder.encode(name, charset));
    if (value != null) {
      builder.append('=');
      builder.append(URLEncoder.encode(String.valueOf(value), charset));
    }
  }

}
