package com.lumalink.transfer.coretest;

import com.lumalink.transfer.core.BuildInfo;
import com.lumalink.transfer.core.FileStore;
import com.lumalink.transfer.core.HttpServerCore;
import com.lumalink.transfer.core.TransferApi;
import com.lumalink.transfer.core.Util;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

/**
 * 用纯 JVM 启动与 Android 端完全相同的 TransferApi + HttpServerCore，
 * 供 tests/test_server.py 对 Java 核心做接口级集成测试。
 * 用法: CoreServerMain --dir <收件目录> --port 8989 --code TEST [--name 客厅电视]
 */
public final class CoreServerMain {
    public static void main(String[] args) throws Exception {
        String dir = "core-received";
        int port = 8989;
        String code = "TEST";
        String name = "客厅电视";
        for (int i = 0; i < args.length; i++) {
            if ("--dir".equals(args[i]) && i + 1 < args.length) dir = args[++i];
            else if ("--port".equals(args[i]) && i + 1 < args.length) port = Integer.parseInt(args[++i]);
            else if ("--code".equals(args[i]) && i + 1 < args.length) code = args[++i];
            else if ("--name".equals(args[i]) && i + 1 < args.length) name = args[++i];
        }
        File root = new File(dir);
        FileStore store = new FileStore(root, null);
        Map<String, byte[]> statics = new HashMap<String, byte[]>();
        statics.put("/", "<!doctype html><html><head><meta charset=\"utf-8\"><title>LumaLink</title></head><body>LumaLink 测试页</body></html>".getBytes(Util.UTF8));
        statics.put("/qr.js", "window.LumaQR = {};".getBytes(Util.UTF8));
        TransferApi api = new TransferApi(store, name, "java-core", BuildInfo.VERSION, code, statics);
        HttpServerCore server = new HttpServerCore(port, 12, api, new HttpServerCore.Logger() {
            public void log(String line) {
                System.out.println("[core] " + line);
                System.out.flush();
            }
        });
        int actual = server.start();
        System.out.println("READY " + actual);
        System.out.flush();
        // 阻塞主线程直到进程被杀
        while (true) Thread.sleep(60000L);
    }
}