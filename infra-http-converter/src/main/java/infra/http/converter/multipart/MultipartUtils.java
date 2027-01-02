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
import java.util.function.Consumer;

import infra.http.HttpLogging;
import infra.logging.Logger;
import infra.util.MultiValueMap;

/**
 * Utilities for multipart HTTP requests and responses.
 *
 * @author <a href="https://github.com/TAKETODAY">海子 Yang</a>
 * @since 1.0
 */
public final class MultipartUtils {

  private static final Logger logger = HttpLogging.forLogName(MultipartUtils.class);

  private MultipartUtils() {
  }

  /**
   * Release the resources of every part, including temporary files.
   * <p>Log each cleanup failure and continue with the remaining parts.
   * The supplied map is left intact.
   *
   * @param parts the parts grouped by name, or {@code null} if none
   * @see Part#cleanup()
   */
  public static void cleanupParts(@Nullable MultiValueMap<String, ? extends Part> parts) {
    cleanupParts(parts, null);
  }

  static void cleanupParts(@Nullable MultiValueMap<String, ? extends Part> parts, @Nullable Consumer<Exception> onFailure) {
    if (parts == null) {
      return;
    }
    for (var values : parts.values()) {
      for (Part part : values) {
        try {
          part.cleanup();
        }
        catch (IOException | RuntimeException ex) {
          if (onFailure != null) {
            onFailure.accept(ex);
          }
          else {
            logger.error("Failed to clean up multipart content", ex);
          }
        }
      }
    }
  }

}
