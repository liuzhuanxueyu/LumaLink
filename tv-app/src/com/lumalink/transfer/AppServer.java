package com.lumalink.transfer;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.lumalink.transfer.core.BuildInfo;
import com.lumalink.transfer.core.FileStore;
import com.lumalink.transfer.core.HttpServerCore;
import com.lumalink.transfer.core.StoredFile;
import com.lumalink.transfer.core.TransferApi;
import com.lumalink.transfer.core.Util;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 进程级单例：持有内置 HTTP 服务、收件箱目录与当前连接信息。
 * Activity 旋转重建时服务不重启；只有用户退出 App（isFinishing）才停止。
 */
public final class AppServer {
    public interface Listener {
        void onServerChanged();
    }

    private static final String TAG = "LumaLink";
    private static AppServer sInstance;

    private final Context appCtx;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Listener> listeners = new ArrayList<Listener>();
    private final String deviceName;
    private FileStore store;
    private HttpServerCore server;
    private String token = "";
    private String ip;
    private int port = -1;
    private String error;
    private boolean usingPublicDir;

    private AppServer(Context ctx) {
        this.appCtx = ctx;
        String model = Build.MODEL == null ? "" : Build.MODEL.trim();
        this.deviceName = model.length() > 0 ? model : "Android 设备";
    }

    public static synchronized AppServer get(Context ctx) {
        if (sInstance == null) {
            sInstance = new AppServer(ctx.getApplicationContext());
            sInstance.start();
        }
        return sInstance;
    }

    /** 权限变化后重建服务（例如刚拿到存储权限，需要把收件箱切到公共 Download 目录）。 */
    public static synchronized AppServer restart(Context ctx) {
        if (sInstance != null) {
            sInstance.stop();
            sInstance = null;
        }
        return get(ctx);
    }

    public static synchronized void stopInstance() {
        if (sInstance != null) {
            sInstance.stop();
            sInstance = null;
        }
    }

    private void start() {
        File root = resolveRoot();
        token = Util.randomCode(4);
        store = new FileStore(root, new FileStore.ChangeListener() {
            public void onChanged() {
                notifyChanged();
            }
        });
        Map<String, byte[]> statics = new LinkedHashMap<String, byte[]>();
        statics.put("/", readAsset("web/index.html"));
        statics.put("/qr.js", readAsset("web/qr.js"));
        TransferApi api = new TransferApi(store, deviceName, "android", BuildInfo.VERSION, token, statics);
        server = new HttpServerCore(BuildInfo.DEFAULT_PORT, BuildInfo.PORT_TRIES, api, new HttpServerCore.Logger() {
            public void log(String line) {
                Log.i(TAG, line);
            }
        });
        try {
            port = server.start();
            error = null;
        } catch (IOException e) {
            port = -1;
            error = e.getMessage();
            Log.e(TAG, "服务启动失败", e);
        }
        ip = NetUtil.pickIp();
        Log.i(TAG, "root=" + root.getAbsolutePath() + " public=" + usingPublicDir + " port=" + port + " ip=" + ip);
    }

    private void stop() {
        if (server != null) {
            server.stop();
            server = null;
        }
    }

    private File resolveRoot() {
        File pub = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "LumaLink");
        if (canWrite(pub)) {
            usingPublicDir = true;
            return pub;
        }
        usingPublicDir = false;
        File dir = new File(appCtx.getExternalFilesDir(null), "received");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    private boolean canWrite(File dir) {
        if (Build.VERSION.SDK_INT >= 23) {
            if (appCtx.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        }
        try {
            if (!dir.exists() && !dir.mkdirs()) return false;
            File probe = new File(dir, ".probe-" + System.nanoTime());
            FileOutputStream fos = new FileOutputStream(probe);
            fos.close();
            return probe.delete();
        } catch (Exception e) {
            return false;
        }
    }

    private byte[] readAsset(String path) {
        InputStream in = null;
        try {
            in = appCtx.getAssets().open(path);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            return out.toByteArray();
        } catch (IOException e) {
            Log.e(TAG, "读取 assets/" + path + " 失败", e);
            return new byte[0];
        } finally {
            if (in != null) {
                try { in.close(); } catch (IOException ignored) {}
            }
        }
    }

    // ---------------- 供界面与 ContentProvider 读取的状态 ----------------

    public String getDeviceName() { return deviceName; }

    public String getToken() { return token; }

    public int getPort() { return port; }

    public String getIp() { return ip; }

    public String getError() { return error; }

    public boolean isUsingPublicDir() { return usingPublicDir; }

    public File getRootPath() { return store == null ? null : store.root(); }

    public FileStore getStore() { return store; }

    public List<StoredFile> listFiles() {
        return store == null ? new ArrayList<StoredFile>() : store.list();
    }

    public boolean deleteFile(String id) {
        return store != null && store.delete(id);
    }

    /** 网络切换（比如从路由器 Wi-Fi 换到手机热点）后由界面调用，刷新 IP 并通知界面重画二维码。 */
    public void refreshNetwork() {
        String newIp = NetUtil.pickIp();
        if (newIp == null ? ip != null : !newIp.equals(ip)) {
            ip = newIp;
            notifyChanged();
        }
    }

    public void addListener(Listener l) {
        if (l != null && !listeners.contains(l)) listeners.add(l);
    }

    public void removeListener(Listener l) {
        listeners.remove(l);
    }

    private void notifyChanged() {
        main.post(new Runnable() {
            public void run() {
                List<Listener> copy = new ArrayList<Listener>(listeners);
                for (int i = 0; i < copy.size(); i++) {
                    try { copy.get(i).onServerChanged(); } catch (Throwable ignored) {}
                }
            }
        });
    }
}