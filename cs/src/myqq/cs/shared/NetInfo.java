package myqq.cs.shared;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Local IPv4 discovery for the server window's connection hint. */
public final class NetInfo {
    private NetInfo() {
    }

    public static List<String> localIPv4Addresses() {
        Set<String> found = new LinkedHashSet<String>();
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface ni = interfaces.nextElement();
                try {
                    if (!ni.isUp()) {
                        continue;
                    }
                } catch (SocketException ignored) {
                    // Still enumerate addresses if possible.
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
            // Return loopback below.
        }
        List<String> result = new ArrayList<String>(found);
        Collections.sort(result);
        if (!result.contains("127.0.0.1")) {
            result.add("127.0.0.1");
        }
        return result;
    }
}
