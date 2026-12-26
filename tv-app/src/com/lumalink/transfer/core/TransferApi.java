package com.lumalink.transfer.core;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * 传输协议路由（Android 端与 PC 端共用同一套契约）：
 *   GET  /                网页端（无需连接码，页面自己弹输入框）
 *   GET  /qr.js           网页端二维码编码器
 *   GET  /api/info        设备信息（需连接码）
 *   GET  /api/files       文件列表
 *   POST /api/upload?name=xxx   请求体即文件原始字节（Content-Length 或 chunked）
 *   GET  /api/download?id=xxx   下载 / 支持单段 Range
 *   POST /api/delete?id=xxx     删除
 * 连接码通过 ?k=CODE、请求头 X-Code 或 Cookie kc=CODE 任一方式提供。
 */
public final class TransferApi implements HttpServerCore.Handler {
    public static final long MAX_UPLOAD_BYTES = 64L * 1024 * 1024 * 1024;

    private final FileStore store;
    private final String deviceName;
    private final String platform;
    private final String version;
    private final String token;
    private final Map<String, byte[]> staticFiles;

    public TransferApi(FileStore store, String deviceName, String platform, String version,
                       String token, Map<String, byte[]> staticFiles) {
        this.store = store;
        this.deviceName = deviceName;
        this.platform = platform;
        this.version = version;
        this.token = token;
        this.staticFiles = staticFiles;
    }

    public HttpResponse handle(HttpRequest req) {
        String method = req.method;
        String path = req.path;

        if ("/".equals(path) || "/index.html".equals(path)) {
            if (!isGet(method)) return methodNotAllowed();
            byte[] index = staticFiles == null ? null : staticFiles.get("/");
            if (index == null) return json(404, err("not_found"));
            HttpResponse r = new HttpResponse(200);
            r.headers.put("Content-Type", "text/html; charset=utf-8");
            r.body = index;
            return r;
        }
        if ("/qr.js".equals(path)) {
            if (!isGet(method)) return methodNotAllowed();
            byte[] js = staticFiles == null ? null : staticFiles.get("/qr.js");
            if (js == null) return json(404, err("not_found"));
            HttpResponse r = new HttpResponse(200);
            r.headers.put("Content-Type", "application/javascript; charset=utf-8");
            r.body = js;
            return r;
        }
        if ("/favicon.ico".equals(path)) return HttpResponse.empty(204);

        if (!path.startsWith("/api/")) return json(404, err("not_found"));
        if (!authorized(req)) return json(401, err("auth_required"));

        if ("/api/info".equals(path)) {
            if (!isGet(method)) return methodNotAllowed();
            return json(200, infoJson());
        }
        if ("/api/files".equals(path)) {
            if (!isGet(method)) return methodNotAllowed();
            return json(200, filesJson());
        }
        if ("/api/upload".equals(path)) {
            if (!"POST".equals(method)) return methodNotAllowed();
            return upload(req);
        }
        if ("/api/download".equals(path)) {
            if (!isGet(method)) return methodNotAllowed();
            return download(req);
        }
        if ("/api/delete".equals(path)) {
            if (!"POST".equals(method)) return methodNotAllowed();
            return delete(req);
        }
        return json(404, err("not_found"));
    }

    private static boolean isGet(String method) {
        return "GET".equals(method) || "HEAD".equals(method);
    }

    private boolean authorized(HttpRequest req) {
        if (token == null || token.length() == 0) return true;
        if (token.equals(req.param("k"))) return true;
        if (token.equals(req.header("x-code"))) return true;
        String cookie = req.header("cookie");
        if (cookie != null) {
            String[] parts = cookie.split(";");
            for (int i = 0; i < parts.length; i++) {
                String t = parts[i].trim();
                if (t.startsWith("kc=") && token.equals(t.substring(3).trim())) return true;
            }
        }
        return false;
    }

    private String infoJson() {
        return "{\"ok\":true,\"name\":\"" + Json.escape(deviceName) + "\",\"platform\":\"" + Json.escape(platform)
                + "\",\"version\":\"" + Json.escape(version) + "\"}";
    }

    private String filesJson() {
        List<StoredFile> files = store.list();
        StringBuilder sb = new StringBuilder(64 + files.size() * 128);
        sb.append("{\"ok\":true,\"files\":[");
        for (int i = 0; i < files.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(fileJson(files.get(i)));
        }
        sb.append("]}");
        return sb.toString();
    }

    private static String fileJson(StoredFile f) {
        return "{\"id\":\"" + f.id + "\",\"name\":\"" + Json.escape(f.name) + "\",\"size\":" + f.size
                + ",\"mtime\":" + f.mtime + ",\"kind\":\"" + f.kind() + "\"}";
    }

    private HttpResponse upload(HttpRequest req) {
        String name = req.param("name");
        if (name == null || name.trim().length() == 0) return json(400, err("missing_name"));
        long len = req.chunked ? -1 : req.contentLength;
        if (len > MAX_UPLOAD_BYTES) return json(413, err("file_too_large"));
        try {
            StoredFile f = store.save(name, req.body, len);
            return json(200, "{\"ok\":true,\"file\":" + fileJson(f) + "}");
        } catch (IOException e) {
            return json(400, err("upload_failed"));
        }
    }

    private HttpResponse delete(HttpRequest req) {
        String id = req.param("id");
        if (id == null || id.length() == 0) return json(400, err("missing_id"));
        if (!store.delete(id)) return json(404, err("not_found"));
        return json(200, "{\"ok\":true}");
    }

    private HttpResponse download(HttpRequest req) {
        StoredFile f = store.find(req.param("id"));
        if (f == null) return json(404, err("not_found"));
        File file = store.fileOf(f);
        if (!file.isFile()) return json(404, err("not_found"));
        long size = file.length();
        long start = 0, end = size - 1;
        int status = 200;

        String range = req.header("range");
        if (range != null && range.length() > 0) {
            if (!range.startsWith("bytes=")) return rangeError(size);
            String spec = range.substring(6).trim();
            int comma = spec.indexOf(',');
            if (comma >= 0) spec = spec.substring(0, comma).trim();
            int dash = spec.indexOf('-');
            if (dash < 0) return rangeError(size);
            String a = spec.substring(0, dash).trim();
            String b = spec.substring(dash + 1).trim();
            if (size == 0) return rangeError(size);
            try {
                if (a.length() == 0) {
                    if (b.length() == 0) return rangeError(size);
                    long n = Long.parseLong(b);
                    if (n <= 0) return rangeError(size);
                    start = Math.max(0, size - n);
                } else {
                    start = Long.parseLong(a);
                    end = b.length() == 0 ? size - 1 : Math.min(Long.parseLong(b), size - 1);
                }
            } catch (NumberFormatException e) {
                return rangeError(size);
            }
            if (start < 0 || start > end || start >= size) return rangeError(size);
            status = 206;
        }

        HttpResponse r = new HttpResponse(status);
        r.headers.put("Content-Type", "application/octet-stream");
        r.headers.put("Content-Disposition", "attachment; filename=\"" + Util.asciiFallback(f.name)
                + "\"; filename*=UTF-8''" + Util.rfc5987(f.name));
        r.headers.put("Accept-Ranges", "bytes");
        r.file = file;
        r.fileOffset = start;
        r.fileLength = size == 0 ? 0 : (end - start + 1);
        if (status == 206) r.headers.put("Content-Range", "bytes " + start + "-" + end + "/" + size);
        return r;
    }

    private HttpResponse rangeError(long size) {
        HttpResponse r = HttpResponse.json(416, err("range_not_satisfiable"));
        r.headers.put("Content-Range", "bytes */" + size);
        return r;
    }

    private static String err(String code) {
        return "{\"ok\":false,\"error\":\"" + Json.escape(code) + "\"}";
    }

    private static HttpResponse json(int status, String body) {
        return HttpResponse.json(status, body);
    }

    private static HttpResponse methodNotAllowed() {
        return json(405, err("method_not_allowed"));
    }
}