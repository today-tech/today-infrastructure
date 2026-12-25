/*
 * Copyright 2017 - 2026 the TODAY authors.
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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import infra.context.annotation.AnnotationConfigApplicationContext;
import infra.http.MediaType;
import infra.http.converter.StringHttpMessageConverter;
import infra.web.DispatcherHandler;
import infra.web.HttpRequestHandler;
import infra.web.async.DeferredResult;
import infra.web.async.WebAsyncTask;
import infra.web.context.support.RequestScope;
import infra.web.handler.StreamingResponseBody;
import infra.web.handler.function.EntityResponse;
import infra.web.handler.method.HandlerMethod;
import infra.web.handler.result.ResponseBodyEmitter;
import infra.web.handler.result.ResponseBodyEmitterReturnValueHandler;
import infra.web.multipart.parsing.DefaultMultipartParser;
import infra.web.server.Http2;
import infra.web.server.GracefulShutdownResult;
import infra.web.server.SimpleHttpRequestExecutor;
import infra.web.server.WebServer;
import io.netty.buffer.ByteBuf;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import io.netty.channel.EventLoop;
import io.netty.handler.codec.http.HttpResponse;
import io.netty.handler.codec.http2.DefaultHttp2ResetFrame;
import io.netty.handler.codec.http2.Http2Error;
import io.netty.util.ReferenceCountUtil;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import static infra.web.HttpRequestHandler.NONE_RETURN_VALUE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIOException;

class AsyncRequestTerminationServerTests {

  private static final String GET = "GET / HTTP/1.1\r\nHost: localhost\r\n\r\n";

  private final AnnotationConfigApplicationContext application = new AnnotationConfigApplicationContext();

  private final ExecutorService executor = Executors.newFixedThreadPool(2);

  private final CountDownLatch releaseCallable = new CountDownLatch(1);

  private final AtomicReference<@Nullable Throwable> failure = new AtomicReference<>();

  @TempDir
  Path uploads;

  private @Nullable WebServer server;

  @AfterEach
  void tearDown() {
    releaseCallable.countDown();
    if (server != null) {
      server.shutdownGracefully(result -> { });
    }
    executor.shutdownNow();
    application.close();
  }

  @Test
  void clientCloseInterruptsCallableAndCompletesRequest() throws Exception {
    var started = new CountDownLatch(1);
    var interrupted = new CountDownLatch(1);
    var completed = new CountDownLatch(1);
    var destructions = new AtomicInteger();
    int port = start(exchange -> {
      RequestScope.instance.registerDestructionCallback("test", destructions::incrementAndGet);
      var task = new WebAsyncTask<>(Duration.ZERO, () -> {
        started.countDown();
        try {
          releaseCallable.await();
        }
        catch (InterruptedException ex) {
          interrupted.countDown();
          Thread.currentThread().interrupt();
        }
        return NONE_RETURN_VALUE;
      });
      task.onCompletion(completed::countDown);
      return task;
    });

    try (Socket client = request(port, GET)) {
      await(started, "Callable to start");
    }

    await(interrupted, "Callable to be interrupted by client close");
    await(completed, "async completion callback");
    assertThat(destructions).hasValue(1);
  }

  @Test
  void clientCloseAlsoCompletesAnEarlierPipelinedRequest() throws Exception {
    var firstReady = new CountDownLatch(1);
    var secondReady = new CountDownLatch(1);
    var completed = new CountDownLatch(2);
    var first = new DeferredResult<Object>();
    var second = new DeferredResult<Object>();
    first.onCompletion(completed::countDown);
    second.onCompletion(completed::countDown);
    int port = start(exchange -> {
      boolean firstRequest = exchange.getRequestURI().equals("/");
      exchange.asyncManager().startDeferredResultProcessing(firstRequest ? first : second);
      (firstRequest ? firstReady : secondReady).countDown();
      return NONE_RETURN_VALUE;
    });

    try (Socket client = request(port, GET)) {
      await(firstReady, "first request is awaiting a result");
      client.getOutputStream().write("GET /second HTTP/1.1\r\nHost: localhost\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
      await(secondReady, "second request is awaiting a result on the same connection");
    }

    await(completed, "both requests completed after closing the connection");
    assertThat(first.setResult(NONE_RETURN_VALUE)).isFalse();
    assertThat(second.setResult(NONE_RETURN_VALUE)).isFalse();
  }

  @Test
  void clientCloseDiscardsAResultQueuedDuringInitialDispatch() throws Exception {
    var ready = new CountDownLatch(1);
    var inactive = new CountDownLatch(1);
    var releaseHandler = new CountDownLatch(1);
    var completed = new CountDownLatch(1);
    var destructions = new AtomicInteger();
    var result = new DeferredResult<Object>();
    result.onCompletion(completed::countDown);
    int port = start(exchange -> {
      RequestScope.instance.registerDestructionCallback("test", destructions::incrementAndGet);
      exchange.asyncManager().startDeferredResultProcessing(result);
      ready.countDown();
      await(releaseHandler, "initial handler released");
      return NONE_RETURN_VALUE;
    }, false, new ChannelConfigurer() {
      @Override
      public void postInitChannel(Channel channel) {
        channel.pipeline().addLast(new ChannelInboundHandlerAdapter() {
          @Override
          public void channelInactive(ChannelHandlerContext ctx) {
            inactive.countDown();
            ctx.fireChannelInactive();
          }
        });
      }
    });

    try {
      try (Socket client = request(port, GET)) {
        await(ready, "initial handler is still running");
        assertThat(result.setResult(NONE_RETURN_VALUE)).isTrue();
      }
      await(inactive, "transport reported the disconnect");
      assertThat(destructions).hasValue(0);
    }
    finally {
      releaseHandler.countDown();
    }

    await(completed, "queued result discarded and request completed");
    assertThat(failure.get()).isInstanceOf(ClosedChannelException.class);
    assertThat(destructions).hasValue(1);
  }

  @Test
  void http2ResetTerminatesOnlyTheAffectedStream() throws Exception {
    var ready = new CountDownLatch(1);
    var otherReady = new CountDownLatch(1);
    var completed = new CountDownLatch(1);
    var body = new AtomicReference<InputStream>();
    var resetCause = new AtomicReference<Throwable>();
    var destructions = new AtomicInteger();
    var completions = new AtomicInteger();
    var reset = new DeferredResult<Object>(Duration.ZERO);
    var other = new DeferredResult<Object>(Duration.ZERO);
    reset.onError(resetCause::set);
    reset.onCompletion(() -> {
      completions.incrementAndGet();
      completed.countDown();
    });
    int port = start(exchange -> {
      if (exchange.getRequestURI().equals("/reset")) {
        RequestScope.instance.registerDestructionCallback("test", destructions::incrementAndGet);
        body.set(exchange.getInputStream());
        exchange.asyncManager().startDeferredResultProcessing(reset);
        ready.countDown();
      }
      else {
        exchange.asyncManager().startDeferredResultProcessing(other);
        otherReady.countDown();
      }
      return NONE_RETURN_VALUE;
    }, true, null);

    try (var client = Http2TestClient.cleartext(port)) {
      var stream = client.openRequest("POST", "/reset", false);
      await(ready, "reset stream is awaiting a result");
      var response = executor.submit(() -> client.get("/other"));
      await(otherReady, "other stream is awaiting a result on the same connection");

      stream.writeAndFlush(new DefaultHttp2ResetFrame(Http2Error.CANCEL)).sync();
      await(completed, "reset stream completed");

      assertThat(resetCause.get()).isInstanceOf(IOException.class).hasMessage("HTTP/2 stream reset: 8");
      assertThatIOException().isThrownBy(body.get()::read).isSameAs(resetCause.get());
      assertThat(reset.setResult(NONE_RETURN_VALUE)).isFalse();
      assertThat(other.setResult(NONE_RETURN_VALUE)).isTrue();
      assertThat(response.get(5, TimeUnit.SECONDS).status()).isEqualTo(200);
      assertThat(destructions).hasValue(1);
      assertThat(completions).hasValue(1);
    }
  }

  @ParameterizedTest
  @ValueSource(booleans = { false, true })
  void sseFinishesOnceOnClientCloseOrWriteFailure(boolean failWrite) throws Exception {
    var completed = new CountDownLatch(1);
    var responseHeads = new AtomicInteger();
    var completions = new AtomicInteger();
    var cause = new AtomicReference<Throwable>();
    var rejectWrite = new AtomicBoolean();
    var eventLoop = new AtomicReference<EventLoop>();
    var completionThread = new AtomicReference<Thread>();
    var writeFailure = new IOException("response body write failed");
    var callbackFailure = new IllegalStateException("error callback failed");
    var emitter = ResponseBodyEmitter.forServerSentEvents();
    emitter.onError(ex -> { throw callbackFailure; });
    emitter.onError(cause::set);
    emitter.onCompletion(() -> { throw new IllegalStateException("completion callback failed"); });
    emitter.onCompletion(() -> {
      completionThread.set(Thread.currentThread());
      completions.incrementAndGet();
      completed.countDown();
    });
    int port = start(exchange -> {
      emitter.send("first event");
      return emitter;
    }, false, new ChannelConfigurer() {
      @Override
      public void postInitChannel(Channel channel) {
        eventLoop.set(channel.eventLoop());
        channel.pipeline().addLast(new ChannelOutboundHandlerAdapter() {
          @Override
          public void write(ChannelHandlerContext ctx, Object message, ChannelPromise promise) {
            if (message instanceof HttpResponse) {
              responseHeads.incrementAndGet();
            }
            if (message instanceof ByteBuf && rejectWrite.get()) {
              ReferenceCountUtil.release(message);
              promise.setFailure(writeFailure);
            }
            else {
              ctx.write(message, promise);
            }
          }
        });
      }
    });

    try (Socket client = request(port, GET)) {
      assertThat(read(client, 12)).isEqualTo("HTTP/1.1 200");
      if (failWrite) {
        rejectWrite.set(true);
        emitter.send("failed event");
        assertThat(new String(client.getInputStream().readAllBytes(), StandardCharsets.US_ASCII))
                .doesNotContain("failed event", "HTTP/1.1").doesNotEndWith("0\r\n\r\n");
      }
    }
    await(completed, "SSE completion");
    assertThat(cause.get()).isSameAs(failure.get()).isInstanceOf(IOException.class);
    assertThat(cause.get().getSuppressed()).contains(callbackFailure);
    if (failWrite) {
      assertThat(cause.get()).isSameAs(writeFailure);
    }
    assertThat(responseHeads).hasValue(1);
    assertThat(completions).hasValue(1);
    assertThat(eventLoop.get().inEventLoop(completionThread.get())).isFalse();
  }

  @ParameterizedTest
  @ValueSource(strings = { "aggregate", "stream", "entity" })
  void disconnectCancelsPublisher(String kind) throws Exception {
    var subscribed = new CountDownLatch(1);
    var cancelled = new CountDownLatch(1);
    var cancellations = new AtomicInteger();
    Runnable cancel = () -> {
      cancellations.incrementAndGet();
      cancelled.countDown();
    };
    var publisher = new PublisherEndpoint(
            Mono.<String>never().doOnRequest(n -> subscribed.countDown()).doOnCancel(cancel),
            Flux.<String>never().doOnRequest(n -> subscribed.countDown()).doOnCancel(cancel));
    var converters = List.of(new StringHttpMessageConverter());
    var handler = new ResponseBodyEmitterReturnValueHandler(List.copyOf(converters));
    int port = start(exchange -> {
      if (kind.equals("entity")) {
        return EntityResponse.fromObject(publisher.aggregate()).build().writeTo(exchange, () -> List.copyOf(converters));
      }
      if (kind.equals("stream")) {
        exchange.setContentType(MediaType.TEXT_EVENT_STREAM);
        handler.handleReturnValue(exchange, new HandlerMethod(publisher, "stream"), publisher.stream());
      }
      else {
        handler.handleReturnValue(exchange, new HandlerMethod(publisher, "aggregate"), publisher.aggregate());
      }
      return NONE_RETURN_VALUE;
    });

    try (Socket client = request(port, GET)) {
      await(subscribed, "upstream subscription has demand");
    }
    await(cancelled, "upstream subscription cancelled");
    assertThat(cancellations).hasValue(1);
  }

  @Test
  void timeoutCancelsCallableAndCompletesWithTimeoutResult() throws Exception {
    var started = new CountDownLatch(1);
    var interrupted = new CountDownLatch(1);
    var completed = new CountDownLatch(1);
    int port = start(exchange -> {
      var task = new WebAsyncTask<>(Duration.ofSeconds(1), () -> {
        started.countDown();
        try {
          releaseCallable.await();
        }
        catch (InterruptedException ex) {
          interrupted.countDown();
          throw ex;
        }
        return NONE_RETURN_VALUE;
      });
      task.onCompletion(completed::countDown);
      return task;
    });

    try (Socket client = request(port, GET)) {
      await(started, "Callable started");
      await(interrupted, "Callable interrupted at timeout");
      await(completed, "timeout completed the request");
      assertThat(read(client, 12)).isEqualTo("HTTP/1.1 503");
    }
  }

  @Test
  void timeoutRejectsAStreamingWriteThatFinishesLate() throws Exception {
    var started = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    var completed = new CountDownLatch(1);
    var writeAttempted = new CountDownLatch(1);
    var lateWriteFailure = new AtomicReference<Throwable>();
    int port = start(exchange -> {
      exchange.asyncManager().setTimeout(Duration.ofSeconds(1));
      exchange.asyncRequest().addCompletionHandler(completed::countDown);
      StreamingResponseBody body = outputStream -> {
        started.countDown();
        for (; ; ) {
          try {
            release.await();
            break;
          }
          catch (InterruptedException ex) {
            // Keep the task alive until the test permits the late write.
          }
        }
        try {
          outputStream.write("late response".getBytes(StandardCharsets.US_ASCII));
        }
        catch (IOException ex) {
          lateWriteFailure.set(ex);
        }
        finally {
          writeAttempted.countDown();
        }
      };
      return body;
    });

    try (Socket client = request(port, GET)) {
      await(started, "streaming task started");
      await(completed, "timeout completed the streaming request");
      assertThat(read(client, 12)).isEqualTo("HTTP/1.1 503");
      release.countDown();
      await(writeAttempted, "late streaming write attempted");
      assertThat(lateWriteFailure.get()).isInstanceOf(IOException.class)
              .hasMessage("The response has already been completed");
    }
    finally {
      release.countDown();
    }
  }

  @Test
  void serverShutdownTerminatesPendingResult() throws Exception {
    var ready = new CountDownLatch(1);
    var completed = new CountDownLatch(1);
    var result = new DeferredResult<Object>(Duration.ZERO);
    result.onCompletion(completed::countDown);
    int port = start(exchange -> {
      exchange.asyncManager().startDeferredResultProcessing(result);
      ready.countDown();
      return NONE_RETURN_VALUE;
    });

    try (Socket client = request(port, GET)) {
      await(ready, "request pending at shutdown");
      server.shutdownGracefully(outcome -> { });
      await(completed, "asynchronous request terminated by shutdown");
      assertThat(client.getInputStream().read()).isEqualTo(-1);
      assertThat(result.setResult(NONE_RETURN_VALUE)).isFalse();
    }
  }

  @ParameterizedTest
  @ValueSource(booleans = { false, true })
  void gracefulShutdownWaitsForAsyncCleanup(boolean initialDispatchRunning) throws Exception {
    var ready = new CountDownLatch(1);
    var releaseDispatch = new CountDownLatch(initialDispatchRunning ? 1 : 0);
    var completionEntered = new CountDownLatch(1);
    var releaseCompletion = new CountDownLatch(1);
    var shutdownReturned = new CountDownLatch(1);
    var shutdownResult = new AtomicReference<GracefulShutdownResult>();
    var result = new DeferredResult<Object>(Duration.ZERO);
    result.onCompletion(() -> {
      completionEntered.countDown();
      try {
        await(releaseCompletion, "completion released");
      }
      catch (InterruptedException ex) {
        Thread.currentThread().interrupt();
      }
    });
    int port = start(exchange -> {
      exchange.asyncManager().startDeferredResultProcessing(result);
      ready.countDown();
      await(releaseDispatch, "initial dispatch released");
      return NONE_RETURN_VALUE;
    });

    try (Socket client = request(port, GET)) {
      await(ready, "request pending at shutdown");
      Thread shutdownThread = new Thread(() -> {
        server.shutdownGracefully(outcome -> {
          shutdownResult.set(outcome);
          shutdownReturned.countDown();
        });
      });
      shutdownThread.start();
      assertThat(client.getInputStream().read()).isEqualTo(-1);
      if (initialDispatchRunning) {
        assertThat(shutdownReturned.await(200, TimeUnit.MILLISECONDS)).isFalse();
        releaseDispatch.countDown();
      }
      await(completionEntered, "async completion started");
      assertThat(shutdownReturned.await(200, TimeUnit.MILLISECONDS)).isFalse();
      releaseCompletion.countDown();
      await(shutdownReturned, "shutdown waited for async cleanup");
      assertThat(shutdownResult).hasValue(GracefulShutdownResult.IDLE);
      assertThat(result.setResult(NONE_RETURN_VALUE)).isFalse();
    }
    finally {
      releaseDispatch.countDown();
      releaseCompletion.countDown();
    }
  }

  @ParameterizedTest
  @ValueSource(booleans = { false, true })
  void releasesUploadAndRequestScopeOnce(boolean disconnect) throws Exception {
    var ready = new CountDownLatch(1);
    var completed = new CountDownLatch(1);
    var destructions = new AtomicInteger();
    var completions = new AtomicInteger();
    var result = new DeferredResult<Object>(Duration.ZERO);
    result.onCompletion(() -> {
      completions.incrementAndGet();
      completed.countDown();
    });
    int port = start(exchange -> {
      RequestScope.instance.registerDestructionCallback("throwing", () -> {
        if (disconnect) {
          throw new IllegalStateException("destruction callback failed");
        }
      });
      RequestScope.instance.registerDestructionCallback("test", destructions::incrementAndGet);
      assertThat(exchange.asMultipartRequest().getPart("upload")).isNotNull();
      exchange.asyncManager().startDeferredResultProcessing(result);
      ready.countDown();
      return NONE_RETURN_VALUE;
    });
    String body = "--test\r\nContent-Disposition: form-data; name=\"upload\"; filename=\"file.txt\"\r\n"
            + "Content-Type: text/plain\r\n\r\nuploaded data\r\n--test--\r\n";
    try (Socket client = request(port, "POST / HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n"
            + "Content-Type: multipart/form-data; boundary=test\r\nContent-Length: " + body.length() + "\r\n\r\n" + body)) {
      await(ready, "upload parsed");
      try (var files = Files.list(uploads)) {
        assertThat(files.count()).isOne();
      }
      if (!disconnect) {
        assertThat(result.setResult(NONE_RETURN_VALUE)).isTrue();
        assertThat(read(client, 12)).isEqualTo("HTTP/1.1 200");
      }
    }

    await(completed, "upload request completed");
    try (var files = Files.list(uploads)) {
      assertThat(files.count()).isZero();
    }
    assertThat(destructions).hasValue(1);
    assertThat(completions).hasValue(1);
  }

  private int start(HttpRequestHandler handler) {
    return start(handler, false, null);
  }

  private int start(HttpRequestHandler handler, boolean http2, @Nullable ChannelConfigurer channelConfigurer) {
    application.refresh();
    var dispatcher = new DispatcherHandler(application);
    dispatcher.setHandlerMapping(exchange -> handler);
    dispatcher.addRequestCompletedActions((exchange, cause) -> failure.set(cause));
    dispatcher.start();

    var parser = new DefaultMultipartParser();
    parser.setTempRepository(uploads);
    parser.setThreshold(0);
    var requestConfig = NettyRequestConfig.forBuilder(false).multipartParser(parser).manualBodyRead(http2)
            .sendErrorHandler((exchange, message) -> { }).build();
    var factory = new NettyWebServerFactory();
    var properties = new NettyServerProperties();
    properties.shutdown.quietPeriod = 0;
    factory.applyFrom(properties);
    factory.setAcceptorThreadCount(1);
    factory.setWorkerThreadCount(1);
    factory.setPort(0);
    factory.setChannelConfigurer(channelConfigurer);
    if (http2) {
      var options = new Http2();
      options.setEnabled(true);
      factory.setHttp2(options);
    }
    factory.setHttpTrafficHandler(new HttpTrafficHandler(requestConfig, application, dispatcher,
            new SimpleHttpRequestExecutor(executor)));
    server = factory.createWebServer();
    server.start();
    return server.getPort();
  }

  private static Socket request(int port, String request) throws IOException {
    var client = new Socket("localhost", port);
    try {
      client.setSoTimeout(5000);
      client.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
      return client;
    }
    catch (IOException ex) {
      client.close();
      throw ex;
    }
  }

  private static String read(Socket client, int length) throws IOException {
    return new String(client.getInputStream().readNBytes(length), StandardCharsets.US_ASCII);
  }

  private static void await(CountDownLatch latch, String description) throws InterruptedException {
    assertThat(latch.await(5, TimeUnit.SECONDS)).as(description).isTrue();
  }

  private record PublisherEndpoint(Mono<String> aggregate, Flux<String> stream) { }

}
