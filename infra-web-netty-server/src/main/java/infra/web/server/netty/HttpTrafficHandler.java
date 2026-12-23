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

import java.io.IOException;

import infra.context.ApplicationContext;
import infra.logging.Logger;
import infra.logging.LoggerFactory;
import infra.util.Assert;
import infra.util.ExceptionUtils;
import infra.util.Feature;
import infra.web.DispatcherHandler;
import infra.web.HttpStatusProvider;
import infra.web.server.HttpRequestExecutor;
import infra.web.socket.CloseStatus;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.handler.codec.http.DefaultFullHttpResponse;
import io.netty.handler.codec.http.HttpContent;
import io.netty.handler.codec.http.HttpHeaderNames;
import io.netty.handler.codec.http.HttpRequest;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.netty.handler.codec.http.HttpVersion;
import io.netty.handler.codec.http.websocketx.CloseWebSocketFrame;
import io.netty.handler.codec.http.websocketx.WebSocketFrame;
import io.netty.handler.codec.http2.DefaultHttp2Headers;
import io.netty.handler.codec.http2.DefaultHttp2HeadersFrame;
import io.netty.handler.codec.http2.Http2DataFrame;
import io.netty.handler.codec.http2.Http2Headers;
import io.netty.handler.codec.http2.Http2HeadersFrame;
import io.netty.handler.codec.http2.Http2ResetFrame;
import io.netty.handler.codec.http2.Http2StreamChannel;
import io.netty.handler.codec.http2.Http2StreamFrame;
import io.netty.util.ReferenceCountUtil;

import static infra.util.FeatureDetector.isPresent;
import static infra.web.socket.handler.ExceptionWebSocketHandler.tryCloseWithError;

/**
 * Handles HTTP traffic in Netty server, processing incoming requests and managing HTTP context.
 * This handler is responsible for creating and managing {@link Http1ServerHttpExchange} instances,
 * delegating request handling to the service executor, and managing WebSocket frames.
 *
 * @author <a href="https://github.com/TAKETODAY">Harry Yang</a>
 * @since 1.0
 */
public class HttpTrafficHandler extends ChannelInboundHandlerAdapter {

  private static final Logger log = LoggerFactory.getLogger(HttpTrafficHandler.class);

  private static final boolean webSocketPresent = isPresent(Feature.WEBSOCKET);

  protected final NettyRequestConfig requestConfig;

  protected final ApplicationContext context;

  protected final DispatcherHandler dispatcherHandler;

  protected final HttpRequestExecutor executor;

  public HttpTrafficHandler(NettyRequestConfig requestConfig, ApplicationContext context,
          DispatcherHandler dispatcherHandler, HttpRequestExecutor executor) {
    Assert.notNull(executor, "HttpRequestExecutor is required");
    Assert.notNull(context, "ApplicationContext is required");
    Assert.notNull(requestConfig, "NettyRequestConfig is required");
    Assert.notNull(dispatcherHandler, "DispatcherHandler is required");
    this.context = context;
    this.executor = executor;
    this.requestConfig = requestConfig;
    this.dispatcherHandler = dispatcherHandler;
  }

  @Override
  public final boolean isSharable() {
    return true;
  }

  @Override
  public final void channelRead(final ChannelHandlerContext ctx, final Object msg) throws IOException {
    if (msg instanceof HttpRequest request) {
      Channel channel = ctx.channel();
      var exchange = new Http1ServerHttpExchange(channel, request, requestConfig, context, dispatcherHandler, this);
      exchange.attach();
      executor.execute(exchange, exchange);
    }
    else if (msg instanceof HttpContent content) {
      NettyServerHttpExchange exchange = NettyServerHttpExchange.lookup(ctx);
      if (exchange != null) {
        exchange.onDataReceived(content);
      }
      else {
        content.release();
      }
    }
    else if (msg instanceof Http2StreamFrame frame) {
      handleHttp2StreamFrame(ctx, frame);
    }
    else if (msg instanceof WebSocketFrame frame) {
      handleWebSocketFrame(ctx, frame);
    }
    else {
      ctx.fireChannelRead(msg);
    }
  }

  private void handleHttp2StreamFrame(ChannelHandlerContext ctx, Http2StreamFrame frame) throws IOException {
    if (frame instanceof Http2HeadersFrame headersFrame) {
      handleHttp2Headers(ctx, headersFrame);
    }
    else if (frame instanceof Http2DataFrame dataFrame) {
      NettyServerHttpExchange exchange = NettyServerHttpExchange.lookup(ctx);
      if (exchange != null) {
        exchange.onDataReceived(dataFrame.content(), dataFrame.isEndStream());
      }
      else {
        dataFrame.release();
      }
    }
    else if (frame instanceof Http2ResetFrame resetFrame) {
      handleHttp2Reset(ctx, resetFrame);
    }
    else {
      ctx.fireChannelRead(frame);
    }
  }

  @Override
  public void userEventTriggered(ChannelHandlerContext ctx, Object evt) {
    // Http2MultiplexHandler delivers RST_STREAM as a child-channel event,
    // independently of the stream's read demand.
    if (evt instanceof Http2ResetFrame resetFrame && ctx.channel() instanceof Http2StreamChannel) {
      handleHttp2Reset(ctx, resetFrame);
    }
    else {
      ctx.fireUserEventTriggered(evt);
    }
  }

  private static void handleHttp2Reset(ChannelHandlerContext ctx, Http2ResetFrame frame) {
    NettyServerHttpExchange exchange = NettyServerHttpExchange.getAndRemove(ctx);
    if (exchange != null) {
      exchange.onError(new IOException("HTTP/2 stream reset: " + frame.errorCode()));
    }
  }

  private void handleHttp2Headers(ChannelHandlerContext ctx, Http2HeadersFrame frame) throws IOException {
    Http2Headers headers = frame.headers();
    if (headers.method() == null) {
      // trailing headers of an already started request
      NettyServerHttpExchange exchange = NettyServerHttpExchange.lookup(ctx);
      if (exchange != null) {
        exchange.onDataReceived(Unpooled.EMPTY_BUFFER, true);
      }
      return;
    }

    Http2StreamChannel channel = (Http2StreamChannel) ctx.channel();
    Http2ServerHttpExchange exchange = new Http2ServerHttpExchange(channel, headers,
            requestConfig, context, dispatcherHandler, this);
    exchange.attach();
    executor.execute(exchange, exchange);
    if (frame.isEndStream()) {
      exchange.onDataReceived(Unpooled.EMPTY_BUFFER, true);
    }
  }

  protected void handleWebSocketFrame(ChannelHandlerContext ctx, WebSocketFrame frame) {
    if (webSocketPresent) {
      Ws.handleFrame(ctx, frame);
    }
    else {
      ctx.fireChannelRead(frame);
    }
  }

  @Override
  public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
    if (webSocketPresent) {
      Ws.exceptionCaught(this, ctx, cause);
    }
    else {
      handleException(ctx.channel(), cause);
    }
  }

  final void handleException(Channel channel, Throwable cause) {
    handleException(NettyServerHttpExchange.lookup(channel), channel, cause);
  }

  final void handleException(@Nullable NettyServerHttpExchange exchange, Channel channel, Throwable cause) {
    if (exchange != null) {
      if (!exchange.terminateTransport(cause)) {
        return;
      }
      if (exchange.hasStartedResponse()) {
        channel.close();
        return;
      }
    }
    if (!channel.isActive()) {
      return;
    }

    try {
      var statusCode = HttpStatusProvider.getStatusCode(cause);
      HttpResponseStatus status = HttpResponseStatus.valueOf(statusCode.first.value());
      Object response;
      if (channel instanceof Http2StreamChannel) {
        Http2Headers headers = new DefaultHttp2Headers()
                .status(status.codeAsText())
                .setInt(HttpHeaderNames.CONTENT_LENGTH, 0);
        response = new DefaultHttp2HeadersFrame(headers, true);
      }
      else {
        var fullResponse = new DefaultFullHttpResponse(HttpVersion.HTTP_1_1, status, Unpooled.EMPTY_BUFFER);
        fullResponse.headers().set(HttpHeaderNames.CONTENT_LENGTH, 0);
        response = fullResponse;
      }
      channel.writeAndFlush(response)
              .addListener(ChannelFutureListener.CLOSE);
    }
    catch (Throwable ex) {
      log.debug("Failed to write error response", ExceptionUtils.aggregate(cause, ex));
      channel.close();
    }
  }

  @Override
  public void channelInactive(ChannelHandlerContext ctx) {
    try {
      NettyServerHttpExchange.onChannelInactive(ctx.channel());
      if (webSocketPresent) {
        Ws.channelInactive(ctx);
      }
    }
    finally {
      ctx.fireChannelInactive();
    }
  }

  private static final class Ws {

    public static void handleFrame(ChannelHandlerContext ctx, WebSocketFrame frame) {
      WebSocketAttribute attr = WebSocketAttribute.find(ctx.channel());
      if (attr == null) {
        ReferenceCountUtil.safeRelease(frame);
        return;
      }
      if (frame instanceof CloseWebSocketFrame cf) {
        attr.close(ctx, CloseStatus.create(cf.statusCode(), cf.reasonText()), log);
        ReferenceCountUtil.safeRelease(frame);
      }
      else {
        attr.session.handleMessage(attr.wsHandler, frame, log);
      }
    }

    public static void exceptionCaught(HttpTrafficHandler handler, ChannelHandlerContext ctx, Throwable cause) {
      var attr = WebSocketAttribute.find(ctx.channel());
      if (attr != null) {
        try {
          attr.wsHandler.onError(attr.session, cause);
        }
        catch (Throwable e) {
          tryCloseWithError(attr.session, e, log);
        }
      }
      else {
        handler.handleException(ctx.channel(), cause);
      }
    }

    public static void channelInactive(ChannelHandlerContext ctx) {
      WebSocketAttribute attr = WebSocketAttribute.find(ctx.channel());
      if (attr != null) {
        attr.close(ctx, CloseStatus.NO_CLOSE_FRAME, log);
      }
    }
  }

}
