import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.Result;
import com.google.zxing.client.result.ResultParser;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.EnumMap;
import java.util.Map;

/** 读取 qr_dump.js 的输出，用 ZXing 逐张解码并比对原文。 */
public final class QrCheck {
    public static void main(String[] args) throws Exception {
        BufferedReader br = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        int pass = 0, fail = 0, idx = 0;
        while (true) {
            String header = br.readLine();
            if (header == null || "END".equals(header.trim())) break;
            String[] parts = header.trim().split(" ");
            String expected = new String(Base64.getDecoder().decode(parts[0]), StandardCharsets.UTF_8);
            int n = Integer.parseInt(parts[1]);
            boolean[][] m = new boolean[n][n];
            for (int y = 0; y < n; y++) {
                String line = br.readLine();
                if (line == null || line.length() != n) throw new IllegalStateException("bad row " + y);
                for (int x = 0; x < n; x++) m[y][x] = line.charAt(x) == '1';
            }
            idx++;
            // 放大 4 倍并加 4 模块静区，转成 ARGB 像素喂给 ZXing
            int scale = 4, quiet = 4;
            int total = (n + quiet * 2) * scale;
            int[] pixels = new int[total * total];
            for (int y = 0; y < total; y++) {
                for (int x = 0; x < total; x++) {
                    int mx = x / scale - quiet;
                    int my = y / scale - quiet;
                    boolean dark = mx >= 0 && my >= 0 && mx < n && my < n && m[my][mx];
                    pixels[y * total + x] = dark ? 0xFF000000 : 0xFFFFFFFF;
                }
            }
            try {
                BinaryBitmap bmp = new BinaryBitmap(new HybridBinarizer(new com.google.zxing.RGBLuminanceSource(total, total, pixels)));
                Map<DecodeHintType, Object> hints = new EnumMap<DecodeHintType, Object>(DecodeHintType.class);
                hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
                hints.put(DecodeHintType.CHARACTER_SET, "UTF-8");
                Result res = new QRCodeReader().decode(bmp, hints);
                String got = res.getText();
                if (expected.equals(got)) {
                    pass++;
                    System.out.println("PASS #" + idx + " size=" + n + " ver=" + ((n - 17) / 4) + " text=" + preview(expected));
                } else {
                    fail++;
                    System.out.println("FAIL #" + idx + " expected=[" + expected + "] got=[" + got + "]");
                }
            } catch (Exception e) {
                fail++;
                System.out.println("FAIL #" + idx + " decode error: " + e + " text=" + preview(expected));
            }
        }
        System.out.println("QR CHECK: PASS=" + pass + " FAIL=" + fail);
        if (fail > 0) System.exit(1);
    }

    private static String preview(String s) {
        String t = s.length() > 48 ? s.substring(0, 45) + "..." : s;
        return "[" + t.replace("\n", " ") + "]";
    }
}