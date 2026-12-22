package com.campusmate.support;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 极简假 HTTP 服务器（测试专用）：按顺序应答一组固定响应，可统计请求数、捕获请求体。
 * 用于 RealLlmClient / RealWechatPushClient 的协议级测试，不依赖真实网络。
 */
public class FakeHttpServer implements AutoCloseable {

    public record Response(String statusLine, String body, long delayMs) {
        public Response(String statusLine, String body) {
            this(statusLine, body, 0);
        }
    }

    private final ServerSocket server;
    private final ExecutorService executor;
    private final List<Response> responses;
    private final AtomicInteger requestCount = new AtomicInteger();
    private final List<String> requestBodies = Collections.synchronizedList(new ArrayList<>());
    private final CountDownLatch served;

    public FakeHttpServer(List<Response> responses) throws IOException {
        this.server = new ServerSocket(0);
        this.responses = List.copyOf(responses);
        this.served = new CountDownLatch(this.responses.size());
        this.executor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "fake-http-server");
            t.setDaemon(true);
            return t;
        });
        executor.submit(() -> {
            try {
                for (Response response : this.responses) {
                    boolean handled = false;
                    try (Socket socket = server.accept()) {
                        requestBodies.add(drainRequest(socket.getInputStream()));
                        requestCount.incrementAndGet();
                        if (response.delayMs() > 0) {
                            Thread.sleep(response.delayMs());
                        }
                        byte[] bodyBytes = response.body().getBytes(StandardCharsets.UTF_8);
                        String head = "HTTP/1.1 " + response.statusLine() + "\r\n"
                                + "Content-Type: application/json\r\n"
                                + "Content-Length: " + bodyBytes.length + "\r\n"
                                + "Connection: close\r\n\r\n";
                        OutputStream out = socket.getOutputStream();
                        out.write(head.getBytes(StandardCharsets.UTF_8));
                        out.write(bodyBytes);
                        out.flush();
                        handled = true;
                    } catch (Exception ignored) {
                        // 客户端已断开（超时测试场景），忽略
                    } finally {
                        if (!handled) {
                            served.countDown();
                        }
                    }
                    if (handled) {
                        served.countDown();
                    }
                }
            } catch (Exception ignored) {
                // accept 被 close() 打断
            }
        });
    }

    public int port() {
        return server.getLocalPort();
    }

    public int requestCount() {
        return requestCount.get();
    }

    /** 按到达顺序返回各请求体（UTF-8 解码），供断言"实际发出去的内容"。 */
    public List<String> requestBodies() {
        synchronized (requestBodies) {
            return List.copyOf(requestBodies);
        }
    }

    /** 等待全部预设响应被处理（有超时保护）。 */
    public boolean awaitAllServed(long millis) throws InterruptedException {
        return served.await(millis, TimeUnit.MILLISECONDS);
    }

    private static String drainRequest(InputStream in) throws IOException {
        StringBuilder headers = new StringBuilder();
        int contentLength = 0;
        int b;
        while ((b = in.read()) != -1) {
            headers.append((char) b);
            if (headers.toString().endsWith("\r\n\r\n")) {
                for (String line : headers.toString().split("\r\n")) {
                    if (line.toLowerCase().startsWith("content-length:")) {
                        contentLength = Integer.parseInt(line.substring(15).trim());
                    }
                }
                break;
            }
        }
        byte[] body = new byte[contentLength];
        for (int i = 0; i < contentLength; i++) {
            body[i] = (byte) in.read();
        }
        return new String(body, StandardCharsets.UTF_8);
    }

    @Override
    public void close() throws IOException {
        server.close();
        executor.shutdownNow();
    }
}
