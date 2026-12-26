package com.lumalink.transfer.core;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 极简 HTTP/1.1 服务端核心（短连接，一请求一连接），零第三方依赖，可在 Android 5.1.1 与 JDK 21 上运行。
 * 支持：Content-Length / chunked 请求体、GET/HEAD/POST、内存或文件区间响应。
 */
public final class HttpServerCore {
    public interface Handler {
        HttpResponse handle(HttpRequest req);
    }

    public interface Logger {
        void log(String line);
    }

    private final int basePort;
    private final int portTries;
    private final Handler handler;
    private final Logger logger;
    private final ExecutorService pool;
    private volatile ServerSocket serverSocket;
    private volatile int port = -1;
    private volatile boolean running = false;
    private Thread acceptThread;

    public HttpServerCore(int basePort, int portTries, Handler handler, Logger logger) {
        this.basePort = basePort;
        this.portTries = Math.max(1, portTries);
        this.handler = handler;
        this.logger = logger;
        final AtomicInteger seq = new AtomicInteger(1);
        this.pool = Executors.newFixedThreadPool(16, new ThreadFactory() {
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "kc-worker-" + seq.getAndIncrement());
                t.setDaemon(true);
                return t;
            }
        });
    }

    /** 在 basePort..basePort+portTries-1 里找第一个可用端口绑定，成功返回实际端口。 */
    public synchronized int start() throws IOException {
        if (running) return port;
        ServerSocket ss = null;
        int bound = -1;
        for (int i = 0; i < portTries; i++) {
            int candidate = basePort + i;
            ServerSocket s = new ServerSocket();
            try {
                s.setReuseAddress(true);
                s.bind(new InetSocketAddress(candidate), 64);
                ss = s;
                bound = candidate;
                break;
            } catch (IOException e) {
                try { s.close(); } catch (IOException ignored) {}
            }
        }
        if (ss == null) throw new IOException("端口 " + basePort + "-" + (basePort + portTries - 1) + " 都被占用");
        serverSocket = ss;
        port = bound;
        running = true;
        acceptThread = new Thread(new Runnable() {
            public void run() { acceptLoop(); }
        }, "kc-accept");
        acceptThread.setDaemon(true);
        acceptThread.start();
        log("服务已启动: http://0.0.0.0:" + bound);
        return bound;
    }

    public synchronized void stop() {
        running = false;
        ServerSocket ss = serverSocket;
        serverSocket = null;
        if (ss != null) {
            try { ss.close(); } catch (IOException ignored) {}
        }
        pool.shutdownNow();
    }

    public int port() {
        return port;
    }

    public boolean isRunning() {
        return running;
    }

    private void acceptLoop() {
        while (running) {
            Socket socket;
            try {
                socket = serverSocket.accept();
            } catch (SocketException e) {
                break;
            } catch (IOException e) {
                if (running) log("accept 失败: " + e);
                continue;
            }
            try {
                pool.execute(new ConnWorker(socket));
            } catch (RejectedExecutionException e) {
                try { socket.close(); } catch (IOException ignored) {}
            }
        }
    }

    private void log(String line) {
        if (logger != null) logger.log(line);
    }

    private static String reason(int status) {
        switch (status) {
            case 200: return "OK";
            case 204: return "No Content";
            case 206: return "Partial Content";
            case 400: return "Bad Request";
            case 401: return "Unauthorized";
            case 403: return "Forbidden";
            case 404: return "Not Found";
            case 405: return "Method Not Allowed";
            case 413: return "Payload Too Large";
            case 416: return "Range Not Satisfiable";
            case 500: return "Internal Server Error";
            default: return "Response";
        }
    }

    private static void writeError(OutputStream out, int status, String code) throws IOException {
        byte[] b = ("{\"ok\":false,\"error\":\"" + Json.escape(code) + "\"}").getBytes(Util.UTF8);
        String head = "HTTP/1.1 " + status + " " + reason(status) + "\r\n"
                + "Content-Type: application/json; charset=utf-8\r\n"
                + "Content-Length: " + b.length + "\r\n"
                + "Connection: close\r\n\r\n";
        out.write(head.getBytes("ISO-8859-1"));
        out.write(b);
        out.flush();
    }

    private void handleSocket(Socket socket) {
        try {
            socket.setSoTimeout(30000);
            socket.setTcpNoDelay(true);
            BufferedInputStream in = new BufferedInputStream(socket.getInputStream(), 16 * 1024);
            OutputStream out = new BufferedOutputStream(socket.getOutputStream(), 16 * 1024);

            String requestLine = readLine(in, 8192);
            if (requestLine == null || requestLine.length() == 0) return;
            int sp1 = requestLine.indexOf(' ');
            int sp2 = requestLine.lastIndexOf(' ');
            if (sp1 <= 0 || sp2 <= sp1) {
                writeError(out, 400, "bad_request");
                return;
            }
            String method = requestLine.substring(0, sp1).toUpperCase(Locale.US);
            String target = requestLine.substring(sp1 + 1, sp2);
            if (target.startsWith("http://") || target.startsWith("https://")) {
                int schemeEnd = target.indexOf("//") + 2;
                int slash = target.indexOf('/', schemeEnd);
                target = slash < 0 ? "/" : target.substring(slash);
            }
            int qm = target.indexOf('?');
            String rawPath = qm >= 0 ? target.substring(0, qm) : target;
            String query = qm >= 0 ? target.substring(qm + 1) : "";
            String path = Util.percentDecode(rawPath, false);

            Map<String, String> headers = new LinkedHashMap<String, String>();
            boolean headerEnd = false;
            for (int i = 0; i < 120; i++) {
                String line = readLine(in, 16384);
                if (line == null) throw new EOFException("headers truncated");
                if (line.length() == 0) { headerEnd = true; break; }
                int colon = line.indexOf(':');
                if (colon <= 0) continue;
                String k = line.substring(0, colon).trim().toLowerCase(Locale.US);
                String v = line.substring(colon + 1).trim();
                String prev = headers.get(k);
                headers.put(k, prev == null ? v : prev + ", " + v);
            }
            if (!headerEnd) {
                writeError(out, 400, "headers_too_large");
                return;
            }

            long contentLength = 0;
            String cl = headers.get("content-length");
            if (cl != null) {
                try {
                    contentLength = Long.parseLong(cl.trim());
                } catch (NumberFormatException e) {
                    writeError(out, 400, "bad_content_length");
                    return;
                }
                if (contentLength < 0) {
                    writeError(out, 400, "bad_content_length");
                    return;
                }
            }
            String te = headers.get("transfer-encoding");
            boolean chunked = te != null && te.toLowerCase(Locale.US).contains("chunked");

            socket.setSoTimeout(180000);
            InputStream body = chunked ? new ChunkedInputStream(in) : new BoundedInputStream(in, contentLength);
            String remote = socket.getInetAddress() != null ? socket.getInetAddress().getHostAddress() : "";
            HttpRequest req = new HttpRequest(method, path, query, headers, body,
                    chunked ? -1 : contentLength, chunked, remote);

            HttpResponse resp;
            try {
                resp = handler.handle(req);
            } catch (ApiException e) {
                resp = HttpResponse.json(e.status, "{\"ok\":false,\"error\":\"" + Json.escape(e.getMessage()) + "\"}");
            } catch (Throwable t) {
                log("handler 异常: " + t);
                resp = HttpResponse.json(500, "{\"ok\":false,\"error\":\"server_error\"}");
            }
            if (resp == null) resp = HttpResponse.json(404, "{\"ok\":false,\"error\":\"not_found\"}");
            writeResponse(out, method, resp);
            out.flush();
        } catch (SocketTimeoutException e) {
            // 客户端迟迟不发数据，直接断开
        } catch (IOException e) {
            // 客户端中途断开（取消上传、刷新页面等），静默忽略
        } catch (Throwable t) {
            log("连接异常: " + t);
        } finally {
            try { socket.close(); } catch (IOException ignored) {}
        }
    }

    private static void writeResponse(OutputStream out, String method, HttpResponse resp) throws IOException {
        long len;
        if (resp.file != null) len = resp.fileLength;
        else len = resp.body != null ? resp.body.length : 0;

        StringBuilder sb = new StringBuilder(256);
        sb.append("HTTP/1.1 ").append(resp.status).append(' ').append(reason(resp.status)).append("\r\n");
        if (resp.body != null && !resp.headers.containsKey("Content-Type")) {
            resp.headers.put("Content-Type", "text/plain; charset=utf-8");
        }
        resp.headers.put("Content-Length", String.valueOf(len));
        resp.headers.put("Connection", "close");
        if (!resp.headers.containsKey("Cache-Control")) resp.headers.put("Cache-Control", "no-store");
        resp.headers.put("X-Content-Type-Options", "nosniff");
        for (Map.Entry<String, String> e : resp.headers.entrySet()) {
            sb.append(e.getKey()).append(": ").append(e.getValue()).append("\r\n");
        }
        sb.append("\r\n");
        out.write(sb.toString().getBytes("ISO-8859-1"));

        if ("HEAD".equals(method) || resp.status == 204) return;
        if (resp.body != null && resp.body.length > 0) {
            out.write(resp.body);
        } else if (resp.file != null && resp.fileLength > 0) {
            copyRange(resp.file, resp.fileOffset, resp.fileLength, out);
        }
    }

    private static void copyRange(File file, long offset, long length, OutputStream out) throws IOException {
        FileInputStream fis = new FileInputStream(file);
        try {
            long skipped = 0;
            while (skipped < offset) {
                long s = fis.skip(offset - skipped);
                if (s <= 0) break;
                skipped += s;
            }
            byte[] buf = new byte[64 * 1024];
            long remaining = length;
            while (remaining > 0) {
                int n = fis.read(buf, 0, (int) Math.min(buf.length, remaining));
                if (n < 0) break;
                out.write(buf, 0, n);
                remaining -= n;
            }
        } finally {
            try { fis.close(); } catch (IOException ignored) {}
        }
    }

    /** 读一行（CRLF 或 LF 结尾），按 ISO-8859-1 解码；立即 EOF 返回 null。 */
    private static String readLine(InputStream in, int maxLen) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream(64);
        while (true) {
            int b = in.read();
            if (b < 0) {
                if (buf.size() == 0) return null;
                break;
            }
            if (b == '\n') break;
            if (buf.size() >= maxLen) throw new IOException("line too long");
            buf.write(b);
        }
        byte[] bytes = buf.toByteArray();
        int len = bytes.length;
        if (len > 0 && bytes[len - 1] == '\r') len--;
        return new String(bytes, 0, len, "ISO-8859-1");
    }

    private final class ConnWorker implements Runnable {
        private final Socket socket;

        ConnWorker(Socket socket) {
            this.socket = socket;
        }

        public void run() {
            handleSocket(socket);
        }
    }

    /** 最多读 remaining 字节；对端提前断开时抛 EOFException，避免把半截上传当完整文件。 */
    static final class BoundedInputStream extends InputStream {
        private final InputStream in;
        private long remaining;

        BoundedInputStream(InputStream in, long length) {
            this.in = in;
            this.remaining = length;
        }

        @Override
        public int read() throws IOException {
            if (remaining <= 0) return -1;
            int b = in.read();
            if (b < 0) throw new EOFException("unexpected end of body");
            remaining--;
            return b;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (len == 0) return 0;
            if (remaining <= 0) return -1;
            int n = in.read(b, off, (int) Math.min(len, remaining));
            if (n < 0) throw new EOFException("unexpected end of body");
            remaining -= n;
            return n;
        }
    }

    /** Transfer-Encoding: chunked 解码流。 */
    static final class ChunkedInputStream extends InputStream {
        private final InputStream in;
        private long remaining = 0;
        private boolean eof = false;
        private final byte[] one = new byte[1];

        ChunkedInputStream(InputStream in) {
            this.in = in;
        }

        private void nextChunk() throws IOException {
            String line = readLine(in, 1024);
            if (line == null) throw new EOFException("chunk header missing");
            int semi = line.indexOf(';');
            String hex = (semi >= 0 ? line.substring(0, semi) : line).trim();
            if (hex.length() == 0) throw new IOException("bad chunk size");
            long size;
            try {
                size = Long.parseLong(hex, 16);
            } catch (NumberFormatException e) {
                throw new IOException("bad chunk size");
            }
            if (size < 0) throw new IOException("bad chunk size");
            if (size == 0) {
                // 读完 trailer 直到空行
                while (true) {
                    String t = readLine(in, 4096);
                    if (t == null || t.length() == 0) break;
                }
                eof = true;
            } else {
                remaining = size;
            }
        }

        private void consumeCrlf() throws IOException {
            int a = in.read();
            if (a == '\r') {
                int b = in.read();
                if (b != '\n') throw new IOException("bad chunk terminator");
            } else if (a != '\n') {
                throw new IOException("bad chunk terminator");
            }
        }

        @Override
        public int read() throws IOException {
            int n = read(one, 0, 1);
            return n < 0 ? -1 : (one[0] & 0xff);
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (len == 0) return 0;
            if (eof) return -1;
            if (remaining == 0) {
                nextChunk();
                if (eof) return -1;
            }
            int n = in.read(b, off, (int) Math.min(len, remaining));
            if (n < 0) throw new EOFException("unexpected end of chunk");
            remaining -= n;
            if (remaining == 0) consumeCrlf();
            return n;
        }
    }
}