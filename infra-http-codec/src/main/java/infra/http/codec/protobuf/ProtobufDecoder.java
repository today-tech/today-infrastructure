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

import com.google.protobuf.CodedInputStream;
import com.google.protobuf.ExtensionRegistry;
import com.google.protobuf.Message;

import org.jspecify.annotations.Nullable;
import org.reactivestreams.Publisher;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Function;

import infra.core.ResolvableType;
import infra.core.codec.Decoder;
import infra.core.codec.DecodingException;
import infra.core.io.buffer.DataBuffer;
import infra.core.io.buffer.DataBufferLimitException;
import infra.core.io.buffer.DataBufferUtils;
import infra.util.Assert;
import infra.util.ConcurrentReferenceHashMap;
import infra.util.MimeType;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * A {@code Decoder} that reads {@link com.google.protobuf.Message}s using
 * <a href="https://developers.google.com/protocol-buffers/">Google Protocol Buffers</a>.
 *
 * <p>Flux values deserialized via
 * {@link #decode(Publisher, ResolvableType, MimeType, Map)} are expected to use
 * <a href="https://developers.google.com/protocol-buffers/docs/techniques?hl=en#streaming">
 * delimited Protobuf messages</a> with the size of each message specified before
 * the message itself. Single values deserialized via
 * {@link #decodeToMono(Publisher, ResolvableType, MimeType, Map)} are expected
 * to use regular Protobuf message format (without the size prepended before
 * the message).
 *
 * <p>Notice that the default instance of a Protobuf message produces an empty byte
 * array, so {@code Mono.just(Msg.getDefaultInstance())} sent over the network
 * will be deserialized as an empty {@link Mono}.
 *
 * <p>To generate {@code Message} Java classes, you need to install the
 * {@code protoc} binary.
 *
 * <p>This decoder requires Protobuf 3 or higher, and supports
 * {@code "application/x-protobuf"} and {@code "application/octet-stream"} with
 * the official {@code "com.google.protobuf:protobuf-java"} library.
 *
 * @author Sebastien Deleuze
 * @author <a href="https://github.com/TAKETODAY">Harry Yang</a>
 * @see ProtobufEncoder
 * @since 1.0
 */
public class ProtobufDecoder extends ProtobufCodecSupport implements Decoder<Message> {

  /** The default max size for aggregating messages. */
  protected static final int DEFAULT_MESSAGE_MAX_SIZE = 256 * 1024;

  private static final ConcurrentMap<Class<?>, Method> methodCache = new ConcurrentReferenceHashMap<>();

  private final ExtensionRegistry extensionRegistry;

  private int maxMessageSize = DEFAULT_MESSAGE_MAX_SIZE;

  /**
   * Construct a new {@code ProtobufDecoder}.
   */
  public ProtobufDecoder() {
    this(ExtensionRegistry.newInstance());
  }

  /**
   * Construct a new {@code ProtobufDecoder} with an initializer that allows the
   * registration of message extensions.
   *
   * @param extensionRegistry a message extension registry
   */
  public ProtobufDecoder(ExtensionRegistry extensionRegistry) {
    Assert.notNull(extensionRegistry, "ExtensionRegistry is required");
    this.extensionRegistry = extensionRegistry;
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
    return Message.class.isAssignableFrom(elementType.toClass()) && supportsMimeType(mimeType);
  }

  @Override
  public Flux<Message> decode(Publisher<DataBuffer> inputStream, ResolvableType elementType,
          @Nullable MimeType mimeType, @Nullable Map<String, Object> hints) {

    MessageDecoderFunction decoderFunction =
            new MessageDecoderFunction(elementType, this.maxMessageSize, initMessageSizeReader());

    return Flux.from(inputStream)
            .flatMapIterable(decoderFunction)
            .concatWith(decoderFunction.endOfInput())
            .doFinally(signalType -> decoderFunction.discard());
  }

  /**
   * Return a reader for message size information encoded in the input stream.
   *
   * @since 1.0
   */
  protected MessageSizeReader initMessageSizeReader() {
    return new DefaultMessageSizeReader();
  }

  @Override
  public Mono<Message> decodeToMono(Publisher<DataBuffer> inputStream, ResolvableType elementType,
          @Nullable MimeType mimeType, @Nullable Map<String, Object> hints) {

    return DataBufferUtils.join(inputStream, this.maxMessageSize)
            .map(dataBuffer -> decode(dataBuffer, elementType, mimeType, hints));
  }

  @Override
  public Message decode(DataBuffer dataBuffer, ResolvableType targetType,
          @Nullable MimeType mimeType, @Nullable Map<String, Object> hints) throws DecodingException {

    try {
      Message.Builder builder = getMessageBuilder(targetType.toClass());
      merge(dataBuffer, builder);
      return builder.build();
    }
    catch (IOException ex) {
      throw new DecodingException("I/O error while parsing input stream", ex);
    }
    catch (Exception ex) {
      throw new DecodingException("Could not read Protobuf message: " + ex.getMessage(), ex);
    }
    finally {
      dataBuffer.release();
    }
  }

  /**
   * Use merge methods on {@link Message.Builder} to read a single message
   * from the given {@code DataBuffer}.
   *
   * @since 1.0
   */
  protected void merge(DataBuffer dataBuffer, Message.Builder builder) throws IOException {
    ByteBuffer byteBuffer = ByteBuffer.allocate(dataBuffer.readableBytes());
    dataBuffer.toByteBuffer(byteBuffer);
    builder.mergeFrom(CodedInputStream.newInstance(byteBuffer), this.extensionRegistry);
  }

  @Override
  public List<MimeType> getDecodableMimeTypes() {
    return getMimeTypes();
  }

  /**
   * Create a new {@code Message.Builder} instance for the given class.
   * <p>This method uses a ConcurrentHashMap for caching method lookups.
   */
  protected static Message.Builder getMessageBuilder(Class<?> clazz) throws Exception {
    Method method = methodCache.get(clazz);
    if (method == null) {
      method = clazz.getMethod("newBuilder");
      methodCache.put(clazz, method);
    }
    return (Message.Builder) method.invoke(clazz);
  }

  /**
   * Component to read the size of a message. Implementations must be stateful
   * and expect size information to be potentially split across input chunks.
   *
   * @since 1.0
   */
  protected interface MessageSizeReader {

    /**
     * Read the message size from the given buffer. This method may be
     * called multiple times before the message size is fully read.
     * <p>Implementations must consume the bytes they read from the
     * buffer, as the decoder relies on this to detect input that ends
     * in the middle of the message size.
     *
     * @return the message size, which may be {@code 0} for an empty
     * message, or {@code null} if the data in the input buffer was
     * insufficient
     */
    @Nullable Integer readMessageSize(DataBuffer input);
  }

  private class MessageDecoderFunction implements Function<DataBuffer, Iterable<? extends Message>> {

    private final ResolvableType elementType;

    private final int maxMessageSize;

    @Nullable
    private DataBuffer output;

    private int messageBytesToRead;

    private boolean messageSizeIncomplete;

    private final MessageSizeReader messageSizeReader;

    MessageDecoderFunction(ResolvableType elementType, int maxMessageSize, MessageSizeReader messageSizeReader) {
      this.elementType = elementType;
      this.maxMessageSize = maxMessageSize;
      this.messageSizeReader = messageSizeReader;
    }

    @Override
    public Iterable<? extends Message> apply(DataBuffer input) {
      try {
        ArrayList<Message> messages = new ArrayList<>();
        int remainingBytesToRead;
        int chunkBytesToRead;

        do {
          if (this.output == null) {
            int readableBytes = input.readableBytes();
            Integer messageSize = this.messageSizeReader.readMessageSize(input);
            if (messageSize == null) {
              if (input.readableBytes() < readableBytes) {
                this.messageSizeIncomplete = true;
              }
              return messages;
            }
            this.messageSizeIncomplete = false;
            this.messageBytesToRead = messageSize;
            if (this.maxMessageSize > 0 && this.messageBytesToRead > this.maxMessageSize) {
              throw new DataBufferLimitException(
                      "The number of bytes to read for message (%d) exceeds the configured limit (%d)"
                              .formatted(this.messageBytesToRead, this.maxMessageSize));
            }
            this.output = input.factory().allocateBuffer(this.messageBytesToRead);
          }

          chunkBytesToRead = Math.min(this.messageBytesToRead, input.readableBytes());
          remainingBytesToRead = input.readableBytes() - chunkBytesToRead;

          byte[] bytesToWrite = new byte[chunkBytesToRead];
          input.read(bytesToWrite, 0, chunkBytesToRead);
          this.output.write(bytesToWrite);
          this.messageBytesToRead -= chunkBytesToRead;

          if (this.messageBytesToRead == 0) {
            ByteBuffer byteBuffer = ByteBuffer.allocate(this.output.readableBytes());
            this.output.toByteBuffer(byteBuffer);
            CodedInputStream stream = CodedInputStream.newInstance(byteBuffer);
            output.release();
            this.output = null;
            Message message = getMessageBuilder(this.elementType.toClass())
                    .mergeFrom(stream, extensionRegistry)
                    .build();
            messages.add(message);
          }
        }
        while (remainingBytesToRead > 0);
        return messages;
      }
      catch (DecodingException ex) {
        throw ex;
      }
      catch (IOException ex) {
        throw new DecodingException("I/O error while parsing input stream", ex);
      }
      catch (Exception ex) {
        throw new DecodingException("Could not read Protobuf message: " + ex.getMessage(), ex);
      }
      finally {
        input.release();
      }
    }

    /**
     * Signal an error if the input ended in the middle of a message.
     */
    Flux<Message> endOfInput() {
      return Flux.defer(() -> {
        if (this.output != null || this.messageSizeIncomplete) {
          return Flux.error(new DecodingException("Unexpected end of input, incomplete Protobuf message"));
        }
        return Flux.empty();
      });
    }

    void discard() {
      if (this.output != null) {
        this.output.release();
      }
    }
  }

  /**
   * Default reader for Protobuf messages.
   * <p>Parses the message size as a varint from the input stream.
   * Inspired by {@link CodedInputStream#readRawVarint32(int, java.io.InputStream)}.
   *
   * @see <a href="https://developers.google.com/protocol-buffers/docs/encoding#varints">Base 128 Varints</a>
   */
  private static final class DefaultMessageSizeReader implements MessageSizeReader {

    private int offset;

    private int messageSize;

    @Override
    public @Nullable Integer readMessageSize(DataBuffer input) {
      if (this.offset == 0) {
        if (input.readableBytes() == 0) {
          return null;
        }
        int firstByte = input.read();
        if ((firstByte & 0x80) == 0) {
          this.messageSize = firstByte;
          return getAndReset();
        }
        this.messageSize = firstByte & 0x7f;
        this.offset = 7;
      }

      if (this.offset < 32) {
        for (; this.offset < 32; this.offset += 7) {
          if (input.readableBytes() == 0) {
            return null;
          }
          final int b = input.read();
          this.messageSize |= (b & 0x7f) << this.offset;
          if ((b & 0x80) == 0) {
            return getAndReset();
          }
        }
      }
      // Keep reading up to 64 bits.
      for (; this.offset < 64; this.offset += 7) {
        if (input.readableBytes() == 0) {
          return null;
        }
        final int b = input.read();
        if ((b & 0x80) == 0) {
          return getAndReset();
        }
      }
      getAndReset();
      throw new DecodingException("Cannot parse message size: malformed varint");
    }

    private Integer getAndReset() {
      Integer result = this.messageSize;
      this.offset = 0;
      this.messageSize = 0;
      return result;
    }
  }

}
