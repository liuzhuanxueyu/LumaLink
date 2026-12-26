package com.lumalink.transfer.core;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * 收件箱目录的文件管理：列表、按 ID 查找、流式保存（先写 .part 再原子改名）、删除。
 * 安全约定：所有文件名先经 {@link #sanitizeName} 清洗；ID = md5(文件名)，绝不用客户端输入拼路径。
 */
public final class FileStore {
    public interface ChangeListener {
        void onChanged();
    }

    private final File root;
    private final ChangeListener listener;

    public FileStore(File root, ChangeListener listener) {
        this.root = root;
        if (!root.exists()) root.mkdirs();
        this.listener = listener;
    }

    public File root() {
        return root;
    }

    public static String fileId(String name) {
        return Util.md5Hex(name);
    }

    public synchronized List<StoredFile> list() {
        List<StoredFile> out = new ArrayList<StoredFile>();
        File[] fs = root.listFiles();
        if (fs != null) {
            for (int i = 0; i < fs.length; i++) {
                File f = fs[i];
                if (!f.isFile()) continue;
                String n = f.getName();
                if (n.startsWith(".") || n.endsWith(".part")) continue;
                out.add(new StoredFile(fileId(n), n, f.length(), f.lastModified()));
            }
        }
        Collections.sort(out, new Comparator<StoredFile>() {
            public int compare(StoredFile a, StoredFile b) {
                if (a.mtime != b.mtime) return a.mtime > b.mtime ? -1 : 1;
                return a.name.compareTo(b.name);
            }
        });
        return out;
    }

    public synchronized StoredFile find(String id) {
        if (id == null || id.length() != 32) return null;
        List<StoredFile> all = list();
        for (int i = 0; i < all.size(); i++) {
            StoredFile f = all.get(i);
            if (f.id.equals(id)) return f;
        }
        return null;
    }

    /** 按精确文件名查找（给 ContentProvider 用，只允许当前目录内已列出的普通文件）。 */
    public synchronized StoredFile findByName(String name) {
        if (name == null || name.length() == 0) return null;
        if (name.indexOf('/') >= 0 || name.indexOf('\\') >= 0 || name.indexOf("..") >= 0 || name.startsWith(".")) return null;
        File f = new File(root, name);
        if (!f.isFile()) return null;
        return new StoredFile(fileId(name), name, f.length(), f.lastModified());
    }

    public File fileOf(StoredFile f) {
        return new File(root, f.name);
    }

    /**
     * 流式保存上传内容。declaredLength >= 0 时校验实际字节数，中途断开或长度不符会删除半成品。
     */
    public StoredFile save(String rawName, InputStream in, long declaredLength) throws IOException {
        String name = sanitizeName(rawName, "file");
        File tmp = new File(root, ".upload-" + System.nanoTime() + "-" + ((int) (Math.random() * 100000)) + ".part");
        long total = 0;
        byte[] buf = new byte[64 * 1024];
        FileOutputStream fos = new FileOutputStream(tmp);
        try {
            int n;
            while ((n = in.read(buf)) != -1) {
                if (n == 0) continue;
                fos.write(buf, 0, n);
                total += n;
            }
            fos.flush();
            fos.close();
            fos = null;
            if (declaredLength >= 0 && total != declaredLength) {
                throw new IOException("incomplete body: " + total + " / " + declaredLength);
            }
        } catch (IOException e) {
            if (fos != null) {
                try { fos.close(); } catch (IOException ignored) {}
            }
            tmp.delete();
            throw e;
        }
        File dest;
        synchronized (this) {
            dest = new File(root, uniqueName(name));
            boolean moved = tmp.renameTo(dest);
            if (!moved) {
                // 某些文件系统在目标已存在时 renameTo 失败：重新取一个唯一名再试一次
                dest = new File(root, uniqueName(dest.getName()));
                moved = tmp.renameTo(dest);
            }
            if (!moved) {
                tmp.delete();
                throw new IOException("rename failed");
            }
        }
        if (listener != null) listener.onChanged();
        return new StoredFile(fileId(dest.getName()), dest.getName(), total, dest.lastModified());
    }

    public synchronized boolean delete(String id) {
        StoredFile f = find(id);
        if (f == null) return false;
        boolean ok = fileOf(f).delete();
        if (ok && listener != null) listener.onChanged();
        return ok;
    }

    private String uniqueName(String name) {
        if (!new File(root, name).exists()) return name;
        String base = name, ext = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            base = name.substring(0, dot);
            ext = name.substring(dot);
        }
        for (int i = 1; i < 10000; i++) {
            String cand = base + " (" + i + ")" + ext;
            if (!new File(root, cand).exists()) return cand;
        }
        return base + " (" + System.currentTimeMillis() + ")" + ext;
    }

    private static boolean isReserved(String stemUpper) {
        if ("CON".equals(stemUpper) || "PRN".equals(stemUpper) || "AUX".equals(stemUpper) || "NUL".equals(stemUpper)) return true;
        if (stemUpper.length() == 4) {
            if (stemUpper.startsWith("COM") || stemUpper.startsWith("LPT")) {
                char d = stemUpper.charAt(3);
                return d >= '1' && d <= '9';
            }
        }
        return false;
    }

    /**
     * 清洗客户端文件名：去掉目录部分、替换各平台非法字符、去掉首尾空格与点、避开 Windows 保留名、
     * 按 UTF-8 字节数截断（保留扩展名）。保证结果一定是单层目录内的合法文件名。
     */
    public static String sanitizeName(String raw, String fallback) {
        String fb = (fallback == null || fallback.length() == 0) ? "file" : fallback;
        if (raw == null) raw = "";
        int slash = Math.max(raw.lastIndexOf('/'), raw.lastIndexOf('\\'));
        if (slash >= 0) raw = raw.substring(slash + 1);
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c < 0x20 || c == 0x7f || c == '<' || c == '>' || c == ':' || c == '"' || c == '|'
                    || c == '?' || c == '*') {
                sb.append('_');
            } else {
                sb.append(c);
            }
        }
        String s = sb.toString();
        int a = 0, b = s.length();
        while (a < b && (s.charAt(a) == ' ' || s.charAt(a) == '.')) a++;
        while (b > a && (s.charAt(b - 1) == ' ' || s.charAt(b - 1) == '.')) b--;
        s = s.substring(a, b);
        if (s.length() == 0) return fb;
        String upper = s.toUpperCase(Locale.US);
        int dot = upper.indexOf('.');
        String stem = dot >= 0 ? upper.substring(0, dot) : upper;
        if (isReserved(stem)) s = "_" + s;

        final int MAX_BYTES = 180;
        if (s.getBytes(Util.UTF8).length > MAX_BYTES) {
            String ext = "";
            int d = s.lastIndexOf('.');
            if (d > 0 && s.length() - d <= 12) ext = s.substring(d);
            String base = s.substring(0, s.length() - ext.length());
            while (base.length() > 0 && (base + ext).getBytes(Util.UTF8).length > MAX_BYTES) {
                base = base.substring(0, base.length() - 1);
            }
            // 处理代理对截断
            if (base.length() > 0 && Character.isHighSurrogate(base.charAt(base.length() - 1))) {
                base = base.substring(0, base.length() - 1);
            }
            s = (base.length() == 0 ? "file" : base) + ext;
        }
        return s;
    }
}