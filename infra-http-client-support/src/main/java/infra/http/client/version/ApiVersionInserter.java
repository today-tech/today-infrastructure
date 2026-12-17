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

// Modifications Copyright 2017 - 2026 the TODAY authors.

package infra.http.client.version;

import org.jspecify.annotations.Nullable;

import java.net.URI;

import infra.http.HttpHeaders;

/**
 * Contract to determine how to insert an API version into the URI or headers
 * of a request.
 *
 * @author Rossen Stoyanchev
 * @author <a href="https://github.com/TAKETODAY">海子 Yang</a>
 * @since 1.0
 */
public interface ApiVersionInserter {

  /**
   * Insert the version into the URI.
   * <p>The default implementation returns the supplied URI unmodified.
   *
   * @param version the version to insert
   * @param uri the URI for the request
   * @return the updated URI, or the original URI unmodified
   */
  default URI insertVersion(Object version, URI uri) {
    return uri;
  }

  /**
   * Insert the version into the request headers.
   * <p>The default implementation does not modify the supplied headers.
   *
   * @param version the version to insert
   * @param headers the request headers
   */
  default void insertVersion(Object version, HttpHeaders headers) {
  }

  /**
   * Create an inserter that sets a header.
   *
   * @param header the name of a header to hold the version
   */
  static ApiVersionInserter forHeader(@Nullable String header) {
    return new DefaultApiVersionInserterBuilder(header, null, null, null).build();
  }

  /**
   * Create an inserter that sets a query parameter.
   *
   * @param queryParam the name of a query parameter to hold the version
   */
  static ApiVersionInserter forQueryParam(@Nullable String queryParam) {
    return new DefaultApiVersionInserterBuilder(null, queryParam, null, null).build();
  }

  /**
   * Create an inserter to set a MediaType parameter on the "Content-Type" header.
   *
   * @param mediaTypeParam the name of the media type parameter to hold the version
   */
  static ApiVersionInserter forMediaTypeParam(@Nullable String mediaTypeParam) {
    return new DefaultApiVersionInserterBuilder(null, null, mediaTypeParam, null).build();
  }

  /**
   * Create an inserter that inserts a version as a path segment in a hierarchical URI.
   * <p>The zero-based index counts only non-empty path segments. The version is
   * inserted just before the segment at that index, or just after the last
   * segment if the index equals the segment count. The path is rebuilt with
   * {@link infra.http.uri.UriComponentsBuilder}, which collapses repeated slashes.
   * A trailing slash on a non-root path is retained.
   * <p>The formatted version must already be encoded as a single path segment.
   * <p>At insertion time, an index greater than the segment count is rejected
   * with {@link IllegalStateException}, and an opaque URI is rejected with
   * {@link IllegalArgumentException} because it has no hierarchical path.
   *
   * @param pathSegmentIndex the index of the path segment to hold the version
   * @throws IllegalArgumentException if the index is negative
   */
  static ApiVersionInserter forPathSegment(@Nullable Integer pathSegmentIndex) {
    return new DefaultApiVersionInserterBuilder(null, null, null, pathSegmentIndex).build();
  }

  /**
   * Create a builder for an {@link ApiVersionInserter}.
   */
  static Builder builder() {
    return new DefaultApiVersionInserterBuilder(null, null, null, null);
  }

  /**
   * Builder for {@link ApiVersionInserter}.
   */
  interface Builder {

    /**
     * Configure the inserter to set a header.
     *
     * @param header the name of the header to hold the version
     */
    Builder useHeader(@Nullable String header);

    /**
     * Configure the inserter to set a query parameter.
     *
     * @param queryParam the name of the query parameter to hold the version
     */
    Builder useQueryParam(@Nullable String queryParam);

    /**
     * Create an inserter to set a MediaType parameter on the "Content-Type" header.
     *
     * @param param the name of the media type parameter to hold the version
     */
    Builder useMediaTypeParam(@Nullable String param);

    /**
     * Configure the inserter to insert a path segment, using the index rules
     * of {@link ApiVersionInserter#forPathSegment(Integer)}.
     *
     * @param pathSegmentIndex the index of the path segment to hold the version,
     * or {@code null} to disable path insertion
     */
    Builder usePathSegment(@Nullable Integer pathSegmentIndex);

    /**
     * Format the version Object into a String using the given {@link ApiVersionFormatter}.
     * <p>By default, the version is formatted with {@link Object#toString()}.
     *
     * @param versionFormatter the formatter to use
     */
    Builder withVersionFormatter(ApiVersionFormatter versionFormatter);

    /**
     * Build the {@link ApiVersionInserter} instance.
     *
     * @throws IllegalArgumentException if the configured path segment index is negative
     */
    ApiVersionInserter build();

  }

}
