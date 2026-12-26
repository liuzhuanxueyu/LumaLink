package com.lumalink.transfer.core;

import java.io.InputStream;
import java.util.Locale;
import java.util.Map;

/** 解析好的 HTTP 请求。body 是按 Content-Length 或 chunked 包装后的有界流。 */
public final class HttpRequest {
    public final String method;
    public final String path;
    public final String query;
    public final Map<String, String> headers;
    public final InputStream body;
    /** 声明的正文长度；chunked 时为 -1。 */
    public final long contentLength;
    public final boolean chunked;
    public final String remoteAddress;

    public HttpRequest(String method, String path, String query, Map<String, String> headers,
                       InputStream body, long contentLength, boolean chunked, String remoteAddress) {
        this.method = method;
        this.path = path;
        this.query = query;
        this.headers = headers;
        this.body = body;
        this.contentLength = contentLength;
        this.chunked = chunked;
        this.remoteAddress = remoteAddress;
    }

    public String header(String name) {
        return headers.get(name.toLowerCase(Locale.US));
    }

    /** 读取 query 参数（已做 URL 解码，'+' 视为空格）。同名参数取第一个。 */
    public String param(String name) {
        String q = query;
        if (q == null || q.length() == 0) return null;
        int start = 0;
        while (start <= q.length()) {
            int amp = q.indexOf('&', start);
            String pair = amp < 0 ? q.substring(start) : q.substring(start, amp);
            if (pair.length() > 0) {
                int eq = pair.indexOf('=');
                String k = eq >= 0 ? pair.substring(0, eq) : pair;
                if (k.equals(name)) {
                    String v = eq >= 0 ? pair.substring(eq + 1) : "";
                    return Util.percentDecode(v, true);
                }
            }
            if (amp < 0) break;
            start = amp + 1;
        }
        return null;
    }
}