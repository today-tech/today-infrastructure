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

import java.io.IOException;

import infra.http.MediaType;
import infra.http.converter.multipart.MultipartDecoder;
import infra.http.converter.multipart.MultipartParseException;
import infra.http.converter.multipart.Part;
import infra.util.Assert;
import infra.util.MultiValueMap;
import infra.web.MultipartException;
import infra.web.ServerHttpExchange;
import infra.web.multipart.MultipartParser;
import infra.web.multipart.MultipartRequest;
import infra.web.server.NotMultipartRequestException;

/**
 * Adapt the blocking multipart parser to MVC requests and their resource lifecycle.
 *
 * @author <a href="https://github.com/TAKETODAY">海子 Yang</a>
 * @since 1.0
 */
public class DefaultMultipartParser extends MultipartDecoder implements MultipartParser {

  @Override
  public MultipartRequest parse(ServerHttpExchange context) throws MultipartException {
    return new DefaultMultipartRequest(this, context);
  }

  /**
   * Read the request body into parts, grouped by field name in encounter order.
   *
   * @param context the exchange containing the multipart request
   * @return the parsed form fields and files
   * @throws MultipartException if parsing the request or storing files fails
   */
  public MultiValueMap<String, Part> parseRequest(ServerHttpExchange context) throws MultipartException {
    if (!context.isMultipart()) {
      throw new NotMultipartRequestException("the request doesn't contain a %s or %s stream, content type header is %s"
              .formatted(MediaType.MULTIPART_FORM_DATA_VALUE, MediaType.MULTIPART_MIXED_VALUE, context.getContentType()), null);
    }
    MediaType contentType = context.getContentType();
    Assert.state(contentType != null, "No contentType");
    try {
      return parseRequestParts(contentType, context.getContentLength(), context.getInputStream());
    }
    catch (IOException | MultipartParseException | IllegalArgumentException ex) {
      throw new MultipartException("Request '%s' failed: %s".formatted(contentType, ex.getMessage()), ex);
    }
  }

}
