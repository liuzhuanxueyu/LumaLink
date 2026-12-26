package com.lumalink.transfer;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.webkit.MimeTypeMap;
import android.widget.Toast;

import com.lumalink.transfer.core.StoredFile;

import java.io.File;

/** 在电视上用遥控器确定键打开收到的文件：APK 走安装器，视频/图片等交给系统播放器。 */
public final class FileOpener {
    private FileOpener() {}

    public static void open(Activity activity, StoredFile f) {
        String kind = f.kind();
        String mime = mimeOf(f.name, kind);

        if ("apk".equals(kind) && Build.VERSION.SDK_INT >= 26) {
            if (!activity.getPackageManager().canRequestPackageInstalls()) {
                try {
                    Intent settings = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + activity.getPackageName()));
                    activity.startActivity(settings);
                    Toast.makeText(activity, "请先允许「LumaLink」安装未知来源应用，再回来按确定键安装",
                            Toast.LENGTH_LONG).show();
                } catch (Exception e) {
                    Toast.makeText(activity, "请在系统设置中允许安装未知来源应用", Toast.LENGTH_LONG).show();
                }
                return;
            }
        }

        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(uriOf(activity, f), mime);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            activity.startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(activity, "没有能打开「" + f.name + "」的应用", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(activity, "打开失败：" + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    static Uri uriOf(Activity activity, StoredFile f) {
        if (Build.VERSION.SDK_INT >= 24) {
            return new Uri.Builder().scheme("content").authority(LocalFileProvider.AUTHORITY).appendPath(f.name).build();
        }
        return Uri.fromFile(new File(AppServer.get(activity).getStore().root(), f.name));
    }

    static String mimeOf(String name, String kind) {
        int dot = name.lastIndexOf('.');
        String ext = dot < 0 ? "" : name.substring(dot + 1).toLowerCase();
        if ("apk".equals(ext)) return "application/vnd.android.package-archive";
        if ("mp4".equals(ext) || "m4v".equals(ext)) return "video/mp4";
        if ("mkv".equals(ext)) return "video/x-matroska";
        if ("avi".equals(ext)) return "video/avi";
        if ("mov".equals(ext)) return "video/quicktime";
        if ("wmv".equals(ext)) return "video/x-ms-wmv";
        if ("flv".equals(ext)) return "video/x-flv";
        if ("ts".equals(ext)) return "video/mp2t";
        if ("webm".equals(ext)) return "video/webm";
        if ("3gp".equals(ext)) return "video/3gpp";
        if ("rmvb".equals(ext) || "rm".equals(ext)) return "video/*";
        if ("mp3".equals(ext)) return "audio/mpeg";
        if ("flac".equals(ext)) return "audio/flac";
        if ("wav".equals(ext)) return "audio/wav";
        if ("aac".equals(ext)) return "audio/aac";
        if ("m4a".equals(ext)) return "audio/mp4";
        if ("ogg".equals(ext)) return "audio/ogg";
        if ("jpg".equals(ext) || "jpeg".equals(ext)) return "image/jpeg";
        if ("png".equals(ext)) return "image/png";
        if ("gif".equals(ext)) return "image/gif";
        if ("webp".equals(ext)) return "image/webp";
        if ("pdf".equals(ext)) return "application/pdf";
        if ("txt".equals(ext)) return "text/plain";
        if ("zip".equals(ext)) return "application/zip";
        String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        if (m != null) return m;
        return "*/*";
    }
}