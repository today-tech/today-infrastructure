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

package infra.http.codec.protobuf;

import com.google.protobuf.Message;
import com.google.protobuf.util.JsonFormat;

import org.jspecify.annotations.Nullable;
import org.reactivestreams.Publisher;

import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import infra.core.ResolvableType;
import infra.core.codec.AbstractDecoder;
import infra.core.codec.DecodingException;
import infra.core.io.buffer.DataBuffer;
import infra.core.io.buffer.DataBufferLimitException;
import infra.core.io.buffer.DataBufferUtils;
import infra.http.MediaType;
import infra.util.ConcurrentReferenceHashMap;
import infra.util.MimeType;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * A {@code Decoder} that reads a JSON byte stream and converts it to
 * <a href="https://developers.google.com/protocol-buffers/">Google Protocol Buffers</a>
 * {@link com.google.protobuf.Message}s.
 *
 * <p>Flux deserialized via
 * {@link #decode(Publisher, ResolvableType, MimeType, Map)} are not supported because
 * the Protobuf Java Util library does not provide a non-blocking parser
 * that splits a JSON stream into tokens.
 * Applications should consider decoding to {@code Mono<Message>} or
 * {@code Mono<List<Message>>}, which will use the supported
 * {@link #decodeToMono(Publisher, ResolvableType, MimeType, Map)}.
 *
 * <p>To generate {@code Message} Java classes, you need to install the
 * {@code protoc} binary.
 *
 * <p>This decoder requires Protobuf 3.29 or higher, and supports
 * {@code "application/json"} and {@code "application/*+json"} with
 * the official {@code "com.google.protobuf:protobuf-java-util"} library.
 *
 * @author Brian Clozel
 * @author <a href="https://github.com/TAKETODAY">Harry Yang</a>
 * @see ProtobufJsonEncoder
 * @since 1.0
 */
public class ProtobufJsonDecoder extends AbstractDecoder<Message> {

  private static final MimeType[] DEFAULT_JSON_MIME_TYPES = {
          MediaType.APPLICATION_JSON, new MediaType("application", "*+json") };

  private static final ConcurrentReferenceHashMap<Class<?>, Method> methodCache = new ConcurrentReferenceHashMap<>();

  private final JsonFormat.Parser parser;

  private int maxMessageSize = 256 * 1024;

  /**
   * Construct a new {@link ProtobufJsonDecoder} using a default {@link JsonFormat.Parser}.
   */
  public ProtobufJsonDecoder() {
    this(JsonFormat.parser(), DEFAULT_JSON_MIME_TYPES);
  }

  /**
   * Construct a new {@link ProtobufJsonDecoder} using the given {@link JsonFormat.Parser}.
   *
   * @param parser the {@link JsonFormat.Parser} to use
   */
  public ProtobufJsonDecoder(JsonFormat.Parser parser) {
    this(parser, DEFAULT_JSON_MIME_TYPES);
  }

  /**
   * Construct a new {@link ProtobufJsonDecoder} using a default {@link JsonFormat.Parser}
   * and custom MIME types.
   *
   * @param supportedMimeTypes the custom MIME types to use
   * @since 1.0
   */
  public ProtobufJsonDecoder(MimeType... supportedMimeTypes) {
    this(JsonFormat.parser(), supportedMimeTypes);
  }

  /**
   * Construct a new {@link ProtobufJsonDecoder} using the given {@link JsonFormat.Parser}
   * and custom MIME types.
   *
   * @param parser the {@link JsonFormat.Parser} to use
   * @param supportedMimeTypes the custom MIME types to use
   * @since 1.0
   */
  public ProtobufJsonDecoder(JsonFormat.Parser parser, MimeType... supportedMimeTypes) {
    super(supportedMimeTypes.clone());
    this.parser = parser;
  }

  /**
   * The max size allowed per message.
   * <p>By default, this is set to 256K.
   *
   * @param maxMessageSize the max size per message, or -1 for unlimited
   */
  public void setMaxMessageSize(int maxMessageSize) {
    this.maxMessageSize = maxMessageSize;
  }

  /**
   * Return the {@link #setMaxMessageSize configured} message size limit.
   */
  public int getMaxMessageSize() {
    return this.maxMessageSize;
  }

  @Override
  public boolean canDecode(ResolvableType elementType, @Nullable MimeType mimeType) {
    return Message.class.isAssignableFrom(elementType.toClass()) && super.canDecode(elementType, mimeType);
  }

  @Override
  public Flux<Message> decode(Publisher<DataBuffer> inputStream, ResolvableType targetType,
          @Nullable MimeType mimeType, @Nullable Map<String, Object> hints) {
    return Flux.error(new UnsupportedOperationException("Protobuf decoder does not support Flux, use Mono<List<...>> instead."));
  }

  @Override
  public Message decode(DataBuffer dataBuffer, ResolvableType targetType,
          @Nullable MimeType mimeType, @Nullable Map<String, Object> hints) throws DecodingException {
    try {
      Message.Builder builder = getMessageBuilder(targetType.toClass());
      this.parser.merge(new InputStreamReader(dataBuffer.asInputStream(), StandardCharsets.UTF_8), builder);
      return builder.build();
    }
    catch (Exception ex) {
      throw new DecodingException("Could not read Protobuf message: " + ex.getMessage(), ex);
    }
    finally {
      dataBuffer.release();
    }
  }

  @Override
  public Mono<Message> decodeToMono(Publisher<DataBuffer> inputStream, ResolvableType elementType,
          @Nullable MimeType mimeType, @Nullable Map<String, Object> hints) {
    return DataBufferUtils.join(inputStream, this.maxMessageSize)
            .map(dataBuffer -> decode(dataBuffer, elementType, mimeType, hints))
            .onErrorMap(DataBufferLimitException.class, exc -> new DecodingException("Could not decode JSON as Protobuf message", exc));
  }

  /**
   * Create a new {@code Message.Builder} instance for the given class.
   * <p>This method uses a {@link ConcurrentReferenceHashMap} for caching method lookups.
   */
  protected static Message.Builder getMessageBuilder(Class<?> clazz) throws Exception {
    Method method = methodCache.get(clazz);
    if (method == null) {
      method = clazz.getMethod("newBuilder");
      methodCache.put(clazz, method);
    }
    return (Message.Builder) method.invoke(clazz);
  }

}
