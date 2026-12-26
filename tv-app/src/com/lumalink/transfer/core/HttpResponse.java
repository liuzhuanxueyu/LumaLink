package com.lumalink.transfer.core;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;

/** 要写回的 HTTP 响应。正文可以是内存 byte[]，也可以是磁盘文件的某个区间（避免大文件读进内存）。 */
public final class HttpResponse {
    public final int status;
    public final Map<String, String> headers = new LinkedHashMap<String, String>();
    public byte[] body;
    public File file;
    public long fileOffset;
    public long fileLength;

    public HttpResponse(int status) {
        this.status = status;
    }

    public static HttpResponse html(String s) {
        HttpResponse r = new HttpResponse(200);
        r.headers.put("Content-Type", "text/html; charset=utf-8");
        r.body = s.getBytes(Util.UTF8);
        return r;
    }

    public static HttpResponse js(String s) {
        HttpResponse r = new HttpResponse(200);
        r.headers.put("Content-Type", "application/javascript; charset=utf-8");
        r.body = s.getBytes(Util.UTF8);
        return r;
    }

    public static HttpResponse json(int status, String s) {
        HttpResponse r = new HttpResponse(status);
        r.headers.put("Content-Type", "application/json; charset=utf-8");
        r.body = s.getBytes(Util.UTF8);
        return r;
    }

    public static HttpResponse empty(int status) {
        return new HttpResponse(status);
    }
}