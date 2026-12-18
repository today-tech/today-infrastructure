/*
 * Copyright 2017 - 2026 the TODAY authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package infra.web.server.netty;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.InputStream;
import java.net.Socket;
import java.nio.channels.ClosedChannelException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import infra.context.ApplicationContext;
import infra.http.converter.StringHttpMessageConverter;
import infra.web.DispatcherHandler;
import infra.web.HttpExchangeHolder;
import infra.web.HttpRequestHandler;
import infra.web.ServerHttpExchange;
import infra.web.async.DeferredResult;
import infra.web.async.AsyncRequestTimeoutException;
import infra.web.async.WebAsyncTask;
import infra.web.context.support.RequestScope;
import infra.web.handler.ReturnValueHandlerManager;
import infra.web.handler.method.HandlerMethod;
import infra.web.handler.result.ResponseBodyEmitter;
import infra.web.handler.result.ResponseBodyEmitterReturnValueHandler;
import infra.web.multipart.parsing.DefaultMultipartParser;
import infra.web.server.Http2;
import infra.web.server.GracefulShutdownResult;
import infra.web.server.SimpleHttpRequestExecutor;
import infra.web.server.WebServer;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import io.netty.handler.codec.http.HttpResponse;
import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.http2.DefaultHttp2ResetFrame;
import io.netty.handler.codec.http2.Http2Error;
import io.netty.util.ReferenceCountUtil;
import reactor.core.publisher.Mono;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIOException;
import static org.mockito.Mockito.mock;

class AsyncTerminationServerTests {

  private final ExecutorService executor = Executors.newFixedThreadPool(2);

  private WebServer server;

  @TempDir
  Path uploads;

  @AfterEach
  void stopServer() {
    try {
      if (server != null) {
        server.stop();
      }
    }
    finally {
      executor.shutdownNow();
    }
  }

  @ParameterizedTest
  @ValueSource(booleans = { false, true })
  void slowTimeoutOrDisconnectCallbackDoesNotBlockIoThread(boolean timeout) throws Exception {
    var ready = new CountDownLatch(1);
    var callbackStarted = new CountDownLatch(1);
    var releaseCallback = new CountDownLatch(1);
    var completed = new CountDownLatch(1);
    var callbackExchange = new AtomicReference<ServerHttpExchange>();
    var callbackThread = new AtomicReference<Thread>();
    var result = new DeferredResult<Object>(timeout ? Duration.ofMillis(100) : Duration.ZERO,
            HttpRequestHandler.NONE_RETURN_VALUE);
    Runnable slowCallback = () -> {
      callbackExchange.set(HttpExchangeHolder.current());
      callbackThread.set(Thread.currentThread());
      callbackStarted.countDown();
      try {
        releaseCallback.await(10, TimeUnit.SECONDS);
      }
      catch (InterruptedException ex) {
        Thread.currentThread().interrupt();
      }
    };
    result.onTimeout(slowCallback);
    result.onError(ex -> slowCallback.run());
    result.onCompletion(completed::countDown);
    var pending = new AtomicReference<NettyServerHttpExchange>();
    int port = start(exchange -> {
      if (exchange.getRequestURI().equals("/pending")) {
        pending.set((NettyServerHttpExchange) exchange);
        exchange.asyncManager().startDeferredResultProcessing(result);
        ready.countDown();
      }
      return HttpRequestHandler.NONE_RETURN_VALUE;
    });

    try (Socket socket = request(port, "GET /pending HTTP/1.1\r\nHost: localhost\r\n\r\n")) {
      await(ready);
      if (!timeout) {
        socket.shutdownOutput();
      }
      await(callbackStarted);
      try (Socket other = request(port, "GET /other HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n")) {
        other.setSoTimeout(2000);
        assertThat(new String(other.getInputStream().readAllBytes(), StandardCharsets.US_ASCII))
                .startsWith("HTTP/1.1 200");
      }
      assertThat(pending.get().channel.eventLoop().inEventLoop(callbackThread.get())).isFalse();
      assertThat(callbackExchange.get()).isSameAs(pending.get());
    }
    finally {
      releaseCallback.countDown();
    }
    await(completed);
  }

  @Test
  void clientDisconnectInterruptsCallableAndCompletesRequest() throws Exception {
    var running = new CountDownLatch(1);
    var interrupted = new CountDownLatch(1);
    var completed = new CountDownLatch(1);
    var scopeDestroyed = new AtomicInteger();
    var release = new CountDownLatch(1);
    int port = start(exchange -> {
      RequestScope.instance.registerDestructionCallback("test", scopeDestroyed::incrementAndGet);
      var task = new WebAsyncTask<>(() -> {
        running.countDown();
        try {
          release.await();
        }
        catch (InterruptedException ex) {
          interrupted.countDown();
          throw ex;
        }
        return null;
      });
      task.onCompletion(completed::countDown);
      exchange.asyncManager().startCallableProcessing(task);
      return HttpRequestHandler.NONE_RETURN_VALUE;
    });

    try {
      try (Socket socket = request(port, "GET / HTTP/1.1\r\nHost: localhost\r\n\r\n")) {
        assertThat(running.await(5, TimeUnit.SECONDS)).as("Callable started").isTrue();
      }
      assertThat(interrupted.await(2, TimeUnit.SECONDS)).as("Callable interrupted on disconnect").isTrue();
      assertThat(completed.await(2, TimeUnit.SECONDS)).as("async completion on disconnect").isTrue();
      assertThat(scopeDestroyed).hasValue(1);
    }
    finally {
      release.countDown();
    }
  }

  @Test
  void http2ResetTerminatesDeferredResultAndBodyWithoutClosingConnection() throws Exception {
    var ready = new CountDownLatch(1);
    var completed = new CountDownLatch(1);
    var failure = new AtomicReference<Throwable>();
    var destruction = new AtomicInteger();
    var completions = new AtomicInteger();
    var body = new AtomicReference<InputStream>();
    var destructionThread = new AtomicReference<Thread>();
    var request = new AtomicReference<NettyServerHttpExchange>();
    var result = new DeferredResult<String>();
    result.onError(failure::set);
    result.onCompletion(() -> {
      completions.incrementAndGet();
      completed.countDown();
    });
    int port = start(exchange -> {
      if (exchange.getRequestURI().equals("/pending")) {
        request.set((NettyServerHttpExchange) exchange);
        RequestScope.instance.registerDestructionCallback("test", () -> {
          destructionThread.set(Thread.currentThread());
          destruction.incrementAndGet();
        });
        body.set(exchange.getInputStream());
        exchange.asyncManager().startDeferredResultProcessing(result);
        ready.countDown();
      }
      return HttpRequestHandler.NONE_RETURN_VALUE;
    }, true, null);

    try (Http2TestClient client = Http2TestClient.cleartext(port)) {
      var stream = client.openPost("/pending");
      await(ready);
      stream.writeAndFlush(new DefaultHttp2ResetFrame(Http2Error.CANCEL)).sync();
      await(completed);

      assertThat(failure.get()).isInstanceOf(IOException.class).hasMessage("HTTP/2 stream reset: 8");
      assertThat(result.setResult("late result")).isFalse();
      assertThat(client.get("/other").status()).isEqualTo(200);
      assertThatIOException().isThrownBy(body.get()::read).withMessage("HTTP/2 stream reset: 8");
      assertThat(destruction).hasValue(1);
      assertThat(request.get().channel.eventLoop().inEventLoop(destructionThread.get())).isFalse();
      assertThat(completions).hasValue(1);
    }
  }

  @Test
  void disconnectCancelsPublisherReturnValue() throws Exception {
    var subscribed = new CountDownLatch(1);
    var cancelled = new CountDownLatch(1);
    var controller = new PublisherController(Mono.<String>never()
            .doOnRequest(n -> subscribed.countDown()).doOnCancel(cancelled::countDown));
    var method = new HandlerMethod(controller, PublisherController.class.getDeclaredMethod("value"));
    var returnValues = new ResponseBodyEmitterReturnValueHandler(List.of(new StringHttpMessageConverter()));
    int port = start(exchange -> {
      returnValues.handleReturnValue(exchange, method, controller.value());
      return HttpRequestHandler.NONE_RETURN_VALUE;
    });

    try (Socket socket = request(port, "GET / HTTP/1.1\r\nHost: localhost\r\n\r\n")) {
      await(subscribed);
    }
    await(cancelled);
  }

  @Test
  void timeoutCancelsCallableAndCompletesOnce() throws Exception {
    var completed = new CountDownLatch(1);
    var running = new CountDownLatch(1);
    var interrupted = new CountDownLatch(1);
    var cause = new AtomicReference<Throwable>();
    var completions = new AtomicInteger();
    var destroyed = new AtomicInteger();
    int port = start(exchange -> {
      RequestScope.instance.registerDestructionCallback("test", destroyed::incrementAndGet);
      var task = new WebAsyncTask<>(Duration.ofSeconds(1), () -> {
        running.countDown();
        try {
          completed.await();
        }
        catch (InterruptedException ex) {
          interrupted.countDown();
          throw ex;
        }
        return null;
      });
      task.onTimeout(AsyncRequestTimeoutException::new);
      task.onCompletion(() -> {
        completions.incrementAndGet();
        completed.countDown();
      });
      exchange.asyncManager().startCallableProcessing(task);
      return HttpRequestHandler.NONE_RETURN_VALUE;
    }, false, null, cause);

    try (Socket socket = request(port, "GET / HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n")) {
      await(running);
      await(interrupted);
      await(completed);
      assertThat(new String(socket.getInputStream().readAllBytes(), StandardCharsets.US_ASCII)).startsWith("HTTP/1.1 503");
    }
    assertThat(cause.get()).isInstanceOf(AsyncRequestTimeoutException.class);
    assertThat(completions).hasValue(1);
    assertThat(destroyed).hasValue(1);
  }

  @ParameterizedTest
  @ValueSource(booleans = { false, true })
  void serverShutdownCompletesPendingAsyncRequest(boolean rejectContinuation) throws Exception {
    var ready = new CountDownLatch(1);
    var completed = new CountDownLatch(1);
    var cause = new AtomicReference<Throwable>();
    var shutdown = new AtomicReference<GracefulShutdownResult>();
    var completedAtShutdown = new AtomicBoolean();
    var result = new DeferredResult<String>();
    result.onError(cause::set);
    result.onCompletion(completed::countDown);
    int port = start(exchange -> {
      exchange.asyncManager().startDeferredResultProcessing(result);
      ready.countDown();
      return HttpRequestHandler.NONE_RETURN_VALUE;
    });

    try (Socket socket = request(port, "GET / HTTP/1.1\r\nHost: localhost\r\n\r\n")) {
      await(ready);
      if (rejectContinuation) {
        executor.shutdown();
        assertThat(executor.awaitTermination(5, TimeUnit.SECONDS)).isTrue();
      }
      server.shutdownGracefully(outcome -> {
        shutdown.set(outcome);
        completedAtShutdown.set(completed.getCount() == 0);
      });
      assertThat(socket.getInputStream().read()).isEqualTo(-1);
    }
    assertThat(shutdown.get()).isEqualTo(GracefulShutdownResult.IDLE);
    assertThat(completedAtShutdown).isTrue();
    assertThat(cause.get()).isInstanceOf(ClosedChannelException.class);
    assertThat(result.setResult("late result")).isFalse();
  }

  @ParameterizedTest
  @ValueSource(booleans = { false, true })
  void sseTerminatesOnceOnDisconnectOrWriteFailure(boolean failWrite) throws Exception {
    var ready = new CountDownLatch(1);
    var completed = new CountDownLatch(1);
    var completions = new AtomicInteger();
    var failure = new AtomicReference<Throwable>();
    var responseHeads = new AtomicInteger();
    var rejectBodyWrite = new AtomicBoolean();
    var writeFailure = new IOException("test response write failed");
    var emitter = ResponseBodyEmitter.forServerSentEvents();
    emitter.onError(failure::set);
    emitter.onCompletion(() -> {
      completions.incrementAndGet();
      completed.countDown();
    });
    var returnValues = new ResponseBodyEmitterReturnValueHandler(List.of(new StringHttpMessageConverter()));
    var configurer = new ChannelConfigurer() {
      @Override
      public void postInitChannel(Channel channel) {
        channel.pipeline().addLast(new ChannelOutboundHandlerAdapter() {
          @Override
          public void write(ChannelHandlerContext ctx, Object message, ChannelPromise promise) {
            if (message instanceof HttpResponse) {
              responseHeads.incrementAndGet();
            }
            if (message instanceof ByteBuf && rejectBodyWrite.get()) {
              ReferenceCountUtil.release(message);
              promise.setFailure(writeFailure);
            }
            else {
              ctx.write(message, promise);
            }
          }
        });
      }
    };
    int port = start(exchange -> {
      returnValues.handleReturnValue(exchange, null, emitter);
      ready.countDown();
      return HttpRequestHandler.NONE_RETURN_VALUE;
    }, false, configurer);

    try (Socket socket = request(port, "GET / HTTP/1.1\r\nHost: localhost\r\n\r\n")) {
      await(ready);
      emitter.send("first event");
      assertThat(new String(socket.getInputStream().readNBytes(12), StandardCharsets.US_ASCII)).isEqualTo("HTTP/1.1 200");
      if (failWrite) {
        rejectBodyWrite.set(true);
        emitter.send("failed event");
        await(completed);
        assertThat(new String(socket.getInputStream().readAllBytes(), StandardCharsets.US_ASCII))
                .doesNotContain("failed event")
                .doesNotEndWith("0\r\n\r\n");
      }
    }
    await(completed);
    if (failWrite) {
      assertThat(failure.get()).isSameAs(writeFailure);
    }
    else {
      assertThat(failure.get()).isInstanceOf(IOException.class);
    }
    assertThat(responseHeads).hasValue(1);
    assertThat(completions).hasValue(1);
  }

  @ParameterizedTest
  @ValueSource(booleans = { false, true })
  void cleansUploadedFileAndRequestScopeOnce(boolean disconnect) throws Exception {
    var ready = new CountDownLatch(1);
    var completed = new CountDownLatch(1);
    var completions = new AtomicInteger();
    var destruction = new AtomicInteger();
    var result = new DeferredResult<Object>(Duration.ZERO);
    result.onCompletion(() -> {
      completions.incrementAndGet();
      completed.countDown();
    });
    int port = start(exchange -> {
      RequestScope.instance.registerDestructionCallback("test", destruction::incrementAndGet);
      exchange.asMultipartRequest().getPart("upload");
      exchange.asyncManager().startDeferredResultProcessing(result);
      ready.countDown();
      return HttpRequestHandler.NONE_RETURN_VALUE;
    });

    String body = "--test\r\nContent-Disposition: form-data; name=\"upload\"; filename=\"file.txt\"\r\n"
            + "Content-Type: text/plain\r\n\r\nuploaded data\r\n--test--\r\n";
    try (Socket socket = request(port, "POST / HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n"
            + "Content-Type: multipart/form-data; boundary=test\r\nContent-Length: " + body.length() + "\r\n\r\n" + body)) {
      await(ready);
      try (var files = Files.list(uploads)) {
        assertThat(files.count()).isEqualTo(1);
      }
      if (!disconnect) {
        assertThat(result.setResult(HttpRequestHandler.NONE_RETURN_VALUE)).isTrue();
        assertThat(new String(socket.getInputStream().readAllBytes(), StandardCharsets.US_ASCII)).startsWith("HTTP/1.1 200");
      }
    }
    await(completed);
    try (var files = Files.list(uploads)) {
      assertThat(files.count()).isZero();
    }
    assertThat(destruction).hasValue(1);
    assertThat(completions).hasValue(1);
  }

  private static void await(CountDownLatch latch) throws InterruptedException {
    assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();
  }

  private static Socket request(int port, String request) throws IOException {
    Socket socket = new Socket("localhost", port);
    try {
      socket.setSoTimeout(5000);
      socket.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
      return socket;
    }
    catch (IOException ex) {
      socket.close();
      throw ex;
    }
  }

  private int start(HttpRequestHandler handler) throws Exception {
    return start(handler, false, null);
  }

  private int start(HttpRequestHandler handler, boolean http2Enabled,
          @Nullable ChannelConfigurer configurer) throws Exception {
    return start(handler, http2Enabled, configurer, new AtomicReference<>());
  }

  private int start(HttpRequestHandler handler, boolean http2Enabled,
          @Nullable ChannelConfigurer configurer, AtomicReference<Throwable> completionCause) throws Exception {
    ApplicationContext context = mock();
    var dispatcher = new DispatcherHandler(context);
    dispatcher.setHandlerMapping(exchange -> handler);
    dispatcher.setReturnValueHandler(new ReturnValueHandlerManager(List.of(new StringHttpMessageConverter())));
    dispatcher.setExceptionHandler((exchange, failure, mappedHandler) -> null);
    dispatcher.addRequestCompletedActions((exchange, failure) -> completionCause.set(failure));
    var parser = new DefaultMultipartParser();
    parser.setTempRepository(uploads);
    parser.setThreshold(0);
    var config = NettyRequestConfig.forBuilder(false).multipartParser(parser).sendErrorHandler(mock()).build();
    var factory = new NettyWebServerFactory();
    factory.setPort(0);
    factory.setWorkerThreadCount(1);
    var serverProperties = new NettyServerProperties();
    serverProperties.shutdown.quietPeriod = 0;
    serverProperties.shutdown.timeout = 1;
    factory.applyFrom(serverProperties);
    factory.setChannelConfigurer(configurer);
    if (http2Enabled) {
      var http2 = new Http2();
      http2.setEnabled(true);
      factory.setHttp2(http2);
    }
    factory.setHttpTrafficHandler(new HttpTrafficHandler(config, context, dispatcher, new SimpleHttpRequestExecutor(executor)));
    server = factory.createWebServer();
    server.start();
    return server.getPort();
  }

  private record PublisherController(Mono<String> value) {
  }

}
