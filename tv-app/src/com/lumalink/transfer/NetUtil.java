package com.lumalink.transfer;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.Enumeration;
import java.util.Locale;

/** 选择本机最适合展示给手机/电脑的局域网 IPv4 地址（优先 wlan，其次 eth/en，忽略回环与 169.254）。 */
public final class NetUtil {
    private NetUtil() {}

    public static String pickIp() {
        String best = null;
        int bestScore = -1;
        try {
            Enumeration<NetworkInterface> ifs = NetworkInterface.getNetworkInterfaces();
            if (ifs == null) return null;
            while (ifs.hasMoreElements()) {
                NetworkInterface ni = ifs.nextElement();
                try {
                    if (!ni.isUp() || ni.isLoopback()) continue;
                } catch (SocketException e) {
                    continue;
                }
                String name = ni.getName() == null ? "" : ni.getName().toLowerCase(Locale.US);
                int score = 1;
                if (name.startsWith("wlan") || name.startsWith("wi-fi") || name.startsWith("wifi")
                        || name.startsWith("ap") || name.startsWith("swlan")) {
                    score = 3;
                } else if (name.startsWith("eth") || name.startsWith("en") || name.startsWith("usb")
                        || name.startsWith("rndis")) {
                    score = 2;
                }
                Enumeration<InetAddress> addrs = ni.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress a = addrs.nextElement();
                    if (!(a instanceof Inet4Address)) continue;
                    if (a.isLoopbackAddress() || !a.isSiteLocalAddress()) continue;
                    String s = a.getHostAddress();
                    if (s == null || s.startsWith("169.254.")) continue;
                    if (score > bestScore) {
                        bestScore = score;
                        best = s;
                    }
                }
            }
        } catch (Exception e) {
            return null;
        }
        return best;
    }
}