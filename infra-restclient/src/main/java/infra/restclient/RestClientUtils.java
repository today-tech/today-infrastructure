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

package infra.restclient;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.Charset;

import infra.http.HttpInputMessage;
import infra.http.HttpMessage;
import infra.http.MediaType;
import infra.http.converter.FormHttpMessageConverter;
import infra.http.converter.HttpMessageConverter;
import infra.lang.Constant;
import infra.util.FileCopyUtils;
import infra.util.MultiValueMap;

/**
 * Internal methods shared between types in this package.
 *
 * @author Arjen Poutsma
 * @author <a href="https://github.com/TAKETODAY">Harry Yang</a>
 * @since 1.0
 */
abstract class RestClientUtils {

  static @Nullable MediaType getRequestContentType(HttpMessageConverter<?> converter, Object body,
          @Nullable MediaType contentType) {
    // Only infer a URL-encoded form when selecting a form writer. Other converters
    // (including custom JSON writers) must see the original content type.
    if (contentType == null && converter instanceof FormHttpMessageConverter && body instanceof MultiValueMap<?, ?> form) {
      for (var values : form.values()) {
        for (Object value : values) {
          if (value != null && !(value instanceof String)) {
            return null;
          }
        }
      }
      return MediaType.APPLICATION_FORM_URLENCODED;
    }
    return contentType;
  }

  public static byte[] getBody(HttpInputMessage message) {
    try {
      return FileCopyUtils.copyToByteArray(message.getBody());
    }
    catch (IOException ignore) {
    }
    return Constant.EMPTY_BYTES;
  }

  public static @Nullable Charset getCharset(HttpMessage response) {
    MediaType contentType = response.getContentType();
    return contentType != null ? contentType.getCharset() : null;
  }

}
