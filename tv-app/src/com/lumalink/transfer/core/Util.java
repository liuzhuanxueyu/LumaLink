package com.lumalink.transfer.core;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.security.SecureRandom;

/** 纯 JDK 工具函数（只用 Java 7 与 Android API 19+ 都有的能力）。 */
public final class Util {
    public static final Charset UTF8 = Charset.forName("UTF-8");
    private static final char[] HEX = "0123456789abcdef".toCharArray();
    /** 去掉容易看混的 0/O/1/I/L。 */
    public static final String CODE_ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";
    private static final SecureRandom RANDOM = new SecureRandom();

    private Util() {}

    public static String md5Hex(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] d = md.digest(s.getBytes(UTF8));
            char[] out = new char[d.length * 2];
            for (int i = 0; i < d.length; i++) {
                int v = d[i] & 0xff;
                out[i * 2] = HEX[v >>> 4];
                out[i * 2 + 1] = HEX[v & 0x0f];
            }
            return new String(out);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    public static String randomCode(int len) {
        StringBuilder sb = new StringBuilder(len);
        for (int i = 0; i < len; i++) {
            sb.append(CODE_ALPHABET.charAt(RANDOM.nextInt(CODE_ALPHABET.length())));
        }
        return sb.toString();
    }

    public static int hexVal(char c) {
        if (c >= '0' && c <= '9') return c - '0';
        if (c >= 'a' && c <= 'f') return c - 'a' + 10;
        if (c >= 'A' && c <= 'F') return c - 'A' + 10;
        return -1;
    }

    /**
     * URL 百分号解码。请求行按 ISO-8859-1 读取，因此 0x00-0xFF 的普通字符按原始字节写出。
     * plusAsSpace 用于 query（表单编码），path 传 false 保留 '+' 字面值。
     */
    public static String percentDecode(String s, boolean plusAsSpace) {
        if (s == null) return null;
        ByteArrayOutputStream out = new ByteArrayOutputStream(s.length());
        int i = 0, n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            if (c == '%' && i + 2 < n) {
                int hi = hexVal(s.charAt(i + 1));
                int lo = hexVal(s.charAt(i + 2));
                if (hi >= 0 && lo >= 0) {
                    out.write((hi << 4) | lo);
                    i += 3;
                    continue;
                }
            }
            if (c == '+' && plusAsSpace) {
                out.write(' ');
                i++;
                continue;
            }
            if (c < 0x100) {
                out.write(c);
            } else {
                byte[] b = String.valueOf(c).getBytes(UTF8);
                out.write(b, 0, b.length);
            }
            i++;
        }
        return new String(out.toByteArray(), UTF8);
    }

    /** RFC 5987 的 attr-char 百分号编码（用于 filename*=UTF-8''...）。 */
    public static String rfc5987(String s) {
        byte[] bytes = s.getBytes(UTF8);
        StringBuilder sb = new StringBuilder(bytes.length * 3);
        for (int i = 0; i < bytes.length; i++) {
            int b = bytes[i] & 0xff;
            if ((b >= 'a' && b <= 'z') || (b >= 'A' && b <= 'Z') || (b >= '0' && b <= '9')
                    || b == '-' || b == '.' || b == '_' || b == '~') {
                sb.append((char) b);
            } else {
                sb.append('%');
                sb.append(Character.toUpperCase(HEX[(b >>> 4) & 0x0f]));
                sb.append(Character.toUpperCase(HEX[b & 0x0f]));
            }
        }
        return sb.toString();
    }

    /** Content-Disposition 里给老浏览器看的 ASCII 兜底文件名。 */
    public static String asciiFallback(String s) {
        if (s == null) return "file";
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < 0x20 || c > 0x7e || c == '"' || c == '\\' || c == ';') sb.append('_');
            else sb.append(c);
        }
        return sb.length() == 0 ? "file" : sb.toString();
    }
}