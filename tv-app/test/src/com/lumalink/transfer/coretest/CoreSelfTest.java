package com.lumalink.transfer.coretest;

import com.lumalink.transfer.core.FileStore;
import com.lumalink.transfer.core.StoredFile;
import com.lumalink.transfer.core.Util;

/** 核心层纯函数自检（文件名清洗、编码、ID）。不依赖 Android。 */
public final class CoreSelfTest {
    private static int failed = 0;

    private static void eq(String label, Object actual, Object expected) {
        if (expected == null ? actual == null : expected.equals(actual)) {
            System.out.println("PASS " + label);
        } else {
            failed++;
            System.out.println("FAIL " + label + " -> expected=[" + expected + "] actual=[" + actual + "]");
        }
    }

    public static void main(String[] args) {
        eq("sanitize plain", FileStore.sanitizeName("视频.mp4", "file"), "视频.mp4");
        eq("sanitize path unix", FileStore.sanitizeName("../../evil.txt", "file"), "evil.txt");
        eq("sanitize path win", FileStore.sanitizeName("C:\\Windows\\evil.bat", "file"), "evil.bat");
        eq("sanitize illegal", FileStore.sanitizeName("a<b>c:\"d|e?f*.txt", "file"), "a_b_c__d_e_f_.txt");
        eq("sanitize reserved", FileStore.sanitizeName("CON.txt", "file"), "_CON.txt");
        eq("sanitize reserved aux", FileStore.sanitizeName("aux", "file"), "_aux");
        eq("sanitize dots", FileStore.sanitizeName("...", "file"), "file");
        eq("sanitize trim dots/spaces", FileStore.sanitizeName("  .name.  ", "file"), "name");
        eq("sanitize nbsp", FileStore.sanitizeName(".hidden", "file"), "hidden");
        eq("sanitize empty", FileStore.sanitizeName("", "file"), "file");
        eq("sanitize null", FileStore.sanitizeName(null, "file"), "file");

        StringBuilder longName = new StringBuilder();
        for (int i = 0; i < 300; i++) longName.append('长');
        longName.append(".mp4");
        String cut = FileStore.sanitizeName(longName.toString(), "file");
        eq("sanitize long keeps ext", cut.endsWith(".mp4"), Boolean.TRUE);
        eq("sanitize long <=180 bytes", cut.getBytes(Util.UTF8).length <= 180, Boolean.TRUE);

        eq("kind apk", StoredFile.kindOf("TV.apk"), "apk");
        eq("kind video mkv", StoredFile.kindOf("a.MKV"), "video");
        eq("kind image", StoredFile.kindOf("x.JPG"), "image");
        eq("kind file", StoredFile.kindOf("noext"), "file");

        eq("md5", Util.md5Hex("abc"), "900150983cd24fb0d6963f7d28e17f72");
        eq("decode plus", Util.percentDecode("a+b%20c%E8%A7%86%E9%A2%91.txt", true), "a b c视频.txt");
        eq("decode keep plus", Util.percentDecode("a+b", false), "a+b");
        eq("rfc5987", Util.rfc5987("视 频.txt"), "%E8%A7%86%20%E9%A2%91.txt");
        eq("ascii fallback", Util.asciiFallback("视 频\"a;b.txt"), "_ __a_b.txt");

        String code = Util.randomCode(4);
        eq("random code len", code.length(), 4);
        eq("random code alphabet", Util.CODE_ALPHABET.indexOf(code.charAt(0)) >= 0, Boolean.TRUE);

        if (failed > 0) {
            System.out.println("SELF TEST FAILED: " + failed);
            System.exit(1);
        }
        System.out.println("SELF TEST OK");
    }
}