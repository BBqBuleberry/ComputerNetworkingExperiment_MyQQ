package myqq.p2p;

import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** IPv4 helpers used by the P2P connection UI. */
public final class NetworkUtil {
    private NetworkUtil() {
    }

    /**
     * Parses a numeric IPv4 literal without performing a DNS lookup.
     */
    public static Inet4Address parseIPv4(String value) {
        if (value == null) {
            throw new IllegalArgumentException("IP 地址不能为空");
        }
        String text = value.trim();
        String[] parts = text.split("\\.", -1);
        if (parts.length != 4) {
            throw new IllegalArgumentException("请输入点分十进制 IPv4 地址，例如 192.168.1.20");
        }
        byte[] bytes = new byte[4];
        for (int i = 0; i < 4; i++) {
            String part = parts[i];
            if (part.length() == 0 || part.length() > 3) {
                throw new IllegalArgumentException("IPv4 地址格式不正确：" + text);
            }
            for (int j = 0; j < part.length(); j++) {
                if (part.charAt(j) < '0' || part.charAt(j) > '9') {
                    throw new IllegalArgumentException("IPv4 地址格式不正确：" + text);
                }
            }
            int number = Integer.parseInt(part);
            if (number < 0 || number > 255) {
                throw new IllegalArgumentException("IPv4 每一段必须是 0～255：" + text);
            }
            bytes[i] = (byte) number;
        }
        try {
            return (Inet4Address) InetAddress.getByAddress(bytes);
        } catch (Exception e) {
            throw new IllegalArgumentException("IPv4 地址格式不正确：" + text);
        }
    }

    /** Compares two IPv4 addresses as unsigned 32-bit integers. */
    public static int compareIPv4(InetAddress left, InetAddress right) {
        byte[] a = left.getAddress();
        byte[] b = right.getAddress();
        int length = Math.min(a.length, b.length);
        for (int i = 0; i < length; i++) {
            int diff = (a[i] & 0xff) - (b[i] & 0xff);
            if (diff != 0) {
                return diff;
            }
        }
        return a.length - b.length;
    }

    /**
     * Returns all usable local IPv4 literals. Physical/Wi-Fi addresses normally
     * come first and loopback is appended last for same-computer testing.
     */
    public static List<String> localIPv4Addresses() {
        final Set<String> found = new LinkedHashSet<String>();
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface ni = interfaces.nextElement();
                try {
                    if (!ni.isUp()) {
                        continue;
                    }
                } catch (SocketException ignored) {
                    // Continue with the addresses that can still be enumerated.
                }
                Enumeration<InetAddress> addresses = ni.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    InetAddress address = addresses.nextElement();
                    if (address instanceof Inet4Address && !address.isLoopbackAddress()
                            && !address.isMulticastAddress() && !address.isAnyLocalAddress()) {
                        found.add(address.getHostAddress());
                    }
                }
            }
        } catch (SocketException ignored) {
            // Fall through to loopback and an explicit message in the UI if needed.
        }
        List<String> result = new ArrayList<String>(found);
        Collections.sort(result, new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                boolean siteA = a.startsWith("192.168.") || a.startsWith("10.") || a.startsWith("172.");
                boolean siteB = b.startsWith("192.168.") || b.startsWith("10.") || b.startsWith("172.");
                if (siteA != siteB) {
                    return siteA ? -1 : 1;
                }
                return compareIPv4(parseIPv4(a), parseIPv4(b));
            }
        });
        if (!result.contains("127.0.0.1")) {
            result.add("127.0.0.1");
        }
        return result;
    }

    /**
     * Asks the OS which local source address it would use for a peer. A
     * connected UDP socket does not send any packet; it only consults the
     * routing table.
     */
    public static String recommendedLocalAddress(String peerIpText) {
        try {
            Inet4Address peer = parseIPv4(peerIpText);
            DatagramSocket probe = new DatagramSocket();
            try {
                probe.connect(peer, 9);
                InetAddress local = probe.getLocalAddress();
                if (local instanceof Inet4Address && !local.isAnyLocalAddress()) {
                    return local.getHostAddress();
                }
            } finally {
                probe.close();
            }
        } catch (Exception ignored) {
            // Use the first enumerated address below.
        }
        List<String> all = localIPv4Addresses();
        return all.isEmpty() ? "127.0.0.1" : all.get(0);
    }
}
