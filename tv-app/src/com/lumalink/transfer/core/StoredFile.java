package com.lumalink.transfer.core;

import java.util.Locale;

/** 已保存文件的一条元数据；对外 ID 是文件名的 MD5，客户端永远拿不到真实路径。 */
public final class StoredFile {
    public final String id;
    public final String name;
    public final long size;
    public final long mtime;

    public StoredFile(String id, String name, long size, long mtime) {
        this.id = id;
        this.name = name;
        this.size = size;
        this.mtime = mtime;
    }

    public String kind() {
        return kindOf(name);
    }

    public static String kindOf(String name) {
        int dot = name.lastIndexOf('.');
        String ext = dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.US);
        if ("apk".equals(ext)) return "apk";
        if ("mp4".equals(ext) || "mkv".equals(ext) || "avi".equals(ext) || "mov".equals(ext) || "wmv".equals(ext)
                || "flv".equals(ext) || "ts".equals(ext) || "m4v".equals(ext) || "webm".equals(ext)
                || "rmvb".equals(ext) || "mpg".equals(ext) || "mpeg".equals(ext) || "3gp".equals(ext)) return "video";
        if ("jpg".equals(ext) || "jpeg".equals(ext) || "png".equals(ext) || "gif".equals(ext) || "webp".equals(ext)
                || "bmp".equals(ext) || "heic".equals(ext)) return "image";
        if ("mp3".equals(ext) || "flac".equals(ext) || "wav".equals(ext) || "aac".equals(ext) || "m4a".equals(ext)
                || "ogg".equals(ext) || "ape".equals(ext)) return "audio";
        if ("zip".equals(ext) || "rar".equals(ext) || "7z".equals(ext) || "tar".equals(ext) || "gz".equals(ext)
                || "apks".equals(ext) || "xapk".equals(ext)) return "archive";
        if ("pdf".equals(ext) || "txt".equals(ext) || "doc".equals(ext) || "docx".equals(ext) || "xls".equals(ext)
                || "xlsx".equals(ext) || "ppt".equals(ext) || "pptx".equals(ext) || "epub".equals(ext)) return "doc";
        return "file";
    }
}