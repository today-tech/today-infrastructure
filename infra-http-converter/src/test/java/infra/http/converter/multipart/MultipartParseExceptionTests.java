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

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.assertj.core.api.Assertions.assertThat;

class MultipartParseExceptionTests {

  @Nested
  class MultipartSizeExceptionTests {

    @Test
    void constructorWithMessagePermittedAndActual() {
      String message = "Request size exceeds limit";
      long permitted = 1024L;
      long actual = 2048L;

      MultipartSizeException exception = new MultipartSizeException(message, permitted, actual);

      assertThat(exception.getMessage()).contains(message);
      assertThat(exception.getPermitted()).isEqualTo(permitted);
      assertThat(exception.getActualSize()).isEqualTo(actual);
      assertThat(exception.getCause()).isNull();
    }

    @Test
    void constructorWithNullMessage() {
      long permitted = 1024L;
      long actual = 2048L;

      MultipartSizeException exception = new MultipartSizeException(null, permitted, actual);

      assertThat(exception.getMessage()).isNotNull();
      assertThat(exception.getPermitted()).isEqualTo(permitted);
      assertThat(exception.getActualSize()).isEqualTo(actual);
    }

    @Test
    void constructorWithZeroValues() {
      String message = "Zero values test";
      long permitted = 0L;
      long actual = 0L;

      MultipartSizeException exception = new MultipartSizeException(message, permitted, actual);

      assertThat(exception.getMessage()).contains(message);
      assertThat(exception.getPermitted()).isEqualTo(permitted);
      assertThat(exception.getActualSize()).isEqualTo(actual);
    }

    @Test
    void constructorWithNegativeValues() {
      String message = "Negative values test";
      long permitted = -1L;
      long actual = -2L;

      MultipartSizeException exception = new MultipartSizeException(message, permitted, actual);

      assertThat(exception.getMessage()).contains(message);
      assertThat(exception.getPermitted()).isEqualTo(permitted);
      assertThat(exception.getActualSize()).isEqualTo(actual);
    }

    @Test
    void exceptionExtendsMultipartParseException() {
      MultipartSizeException exception = new MultipartSizeException("test", 100L, 200L);

      assertThat(exception).isInstanceOf(MultipartParseException.class);
    }

    @Test
    void serialVersionUidIsSet() throws NoSuchFieldException, IllegalAccessException {
      Field field = MultipartSizeException.class.getDeclaredField("serialVersionUID");
      field.setAccessible(true);
      long serialVersionUID = field.getLong(null);

      assertThat(serialVersionUID).isEqualTo(1L);
    }

  }

  @Nested
  class MultipartFieldCountLimitExceptionTests {
    @Test
    void constructorInitializesFieldsCorrectly() {
      String message = "Field count limit exceeded";
      long limit = 100L;
      long actual = 150L;

      MultipartFieldCountLimitException exception = new MultipartFieldCountLimitException(message, limit, actual);

      assertThat(exception.getMessage()).contains(message);
      assertThat(exception.getPermitted()).isEqualTo(limit);
      assertThat(exception.getActualSize()).isEqualTo(actual);
      assertThat(exception.getCause()).isNull();
    }

    @Test
    void exceptionExtendsMultipartSizeException() {
      MultipartFieldCountLimitException exception = new MultipartFieldCountLimitException("test", 10L, 20L);

      assertThat(exception).isInstanceOf(MultipartSizeException.class);
    }

    @Test
    void serialVersionUidIsSet() throws Exception {
      Field field = MultipartFieldCountLimitException.class.getDeclaredField("serialVersionUID");
      field.setAccessible(true);
      long serialVersionUID = field.getLong(null);

      assertThat(serialVersionUID).isEqualTo(1L);
    }

    @Test
    void constructorWithNullMessage() {
      long limit = 50L;
      long actual = 75L;

      MultipartFieldCountLimitException exception = new MultipartFieldCountLimitException(null, limit, actual);

      assertThat(exception.getMessage()).isNotNull();
      assertThat(exception.getPermitted()).isEqualTo(limit);
      assertThat(exception.getActualSize()).isEqualTo(actual);
    }

  }

  @Nested
  class MalformedStreamExceptionTests {

    @Test
    void constructorWithMessageOnly() {
      String message = "Stream is malformed";

      MalformedStreamException exception = new MalformedStreamException(message);

      assertThat(exception.getMessage()).contains(message);
      assertThat(exception.getCause()).isNull();
    }

    @Test
    void constructorWithMessageAndCause() {
      String message = "Stream is malformed";
      Throwable cause = new RuntimeException("IO error");

      MalformedStreamException exception = new MalformedStreamException(message, cause);

      assertThat(exception.getMessage()).contains(message);
      assertThat(exception.getCause()).isSameAs(cause);
    }

    @Test
    void exceptionExtendsMultipartParseException() {
      MalformedStreamException exception = new MalformedStreamException("test");

      assertThat(exception).isInstanceOf(MultipartParseException.class);
    }

    @Test
    void serialVersionUidIsSet() throws Exception {
      Field field = MalformedStreamException.class.getDeclaredField("serialVersionUID");
      field.setAccessible(true);
      long serialVersionUID = field.getLong(null);

      assertThat(serialVersionUID).isEqualTo(2L);
    }

  }

  @Nested
  class MultipartBoundaryExceptionTests {

    @Test
    void constructorWithMessageOnly() {
      String message = "Invalid boundary token";

      MultipartBoundaryException exception = new MultipartBoundaryException(message);

      assertThat(exception.getMessage()).contains(message);
      assertThat(exception.getCause()).isNull();
    }

    @Test
    void exceptionExtendsMultipartParseException() {
      MultipartBoundaryException exception = new MultipartBoundaryException("test");

      assertThat(exception).isInstanceOf(MultipartParseException.class);
    }

    @Test
    void serialVersionUidIsSet() throws Exception {
      Field field = MultipartBoundaryException.class.getDeclaredField("serialVersionUID");
      field.setAccessible(true);
      long serialVersionUID = field.getLong(null);

      assertThat(serialVersionUID).isEqualTo(1L);
    }

  }

  @Nested
  class ItemSkippedExceptionTests {

    @Test
    void constructorWithMessageOnly() {
      String message = "Item skipped due to hasNext() call";

      ItemSkippedException exception = new ItemSkippedException(message);

      assertThat(exception.getMessage()).contains(message);
      assertThat(exception.getCause()).isNull();
    }

    @Test
    void exceptionExtendsMultipartParseException() {
      ItemSkippedException exception = new ItemSkippedException("test");

      assertThat(exception).isInstanceOf(MultipartParseException.class);
    }

    @Test
    void serialVersionUidIsSet() throws Exception {
      Field field = ItemSkippedException.class.getDeclaredField("serialVersionUID");
      field.setAccessible(true);
      long serialVersionUID = field.getLong(null);

      assertThat(serialVersionUID).isEqualTo(1L);
    }

  }

}
