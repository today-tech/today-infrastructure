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

import infra.http.HttpInputMessage;
import infra.util.MultiValueMap;

/**
 * An HTTP input message that manages parsing, caching and cleanup of its
 * multipart content. Consumers must obtain the parts before reading the raw
 * stream, which may only be available once.
 *
 * @author <a href="https://github.com/TAKETODAY">海子 Yang</a>
 * @since 1.0
 */
public interface MultipartInputMessage extends HttpInputMessage {

  /**
   * Return the parts of this multipart message, parsing them on first access.
   * The message owner is responsible for releasing the parts.
   */
  MultiValueMap<String, Part> getMultipartParts();

}
