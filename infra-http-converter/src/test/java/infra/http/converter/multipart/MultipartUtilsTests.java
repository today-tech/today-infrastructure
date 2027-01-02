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

import org.junit.jupiter.api.Test;

import java.io.IOException;

import infra.util.MultiValueMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;

class MultipartUtilsTests {

  @Test
  void acceptsNullAndEmptyParts() {
    assertThatNoException().isThrownBy(() -> MultipartUtils.cleanupParts(null));
    assertThatNoException().isThrownBy(() -> MultipartUtils.cleanupParts(MultiValueMap.forLinkedHashMap()));
  }

  @Test
  void cleansEveryPartAfterFailureWithoutChangingTheMap() throws IOException {
    Part first = mock(Part.class);
    Part second = mock(Part.class);
    Part third = mock(Part.class);
    willThrow(new IllegalStateException("cleanup failed")).given(first).cleanup();
    var parts = MultiValueMap.<String, Part>forLinkedHashMap();
    parts.add("files", first);
    parts.add("files", second);
    parts.add("metadata", third);

    MultipartUtils.cleanupParts(parts);

    then(first).should().cleanup();
    then(second).should().cleanup();
    then(third).should().cleanup();
    assertThat(parts.get("files")).containsExactly(first, second);
    assertThat(parts.get("metadata")).containsExactly(third);
  }

  @Test
  void attachesEachCleanupFailureToTheOriginalException() throws IOException {
    var failure = new MultipartParseException("malformed body");
    var firstFailure = new IOException("cannot delete file");
    var secondFailure = new IllegalStateException("cannot release part");
    Part first = mock(Part.class);
    Part second = mock(Part.class);
    willThrow(firstFailure).given(first).cleanup();
    willThrow(secondFailure).given(second).cleanup();
    var parts = MultiValueMap.<String, Part>forLinkedHashMap();
    parts.add("files", first);
    parts.add("files", second);

    MultipartUtils.cleanupParts(parts, failure::addSuppressed);

    assertThat(failure.getSuppressed()).containsExactly(firstFailure, secondFailure);
  }

}
