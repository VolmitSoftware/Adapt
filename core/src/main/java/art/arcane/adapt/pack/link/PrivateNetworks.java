package art.arcane.adapt.pack.link;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;

/**
 * Addresses a player on the public internet cannot reach: the any-address, loopback, the IPv4 private ranges
 * 10/8, 172.16/12 and 192.168/16, link-local 169.254/16, carrier-grade NAT 100.64/10, and IPv6 unique-local fc00::/7
 * and link-local fe80::/10.
 */
public final class PrivateNetworks {
  private PrivateNetworks() {
  }

  /** True when {@code address} is in one of the private ranges; false for null. */
  public static boolean contains(InetAddress address) {
    if (address == null) {
      return false;
    }
    if (address.isAnyLocalAddress() || address.isLoopbackAddress()) {
      return true;
    }
    byte[] bytes = address.getAddress();
    if (address instanceof Inet4Address) {
      int first = bytes[0] & 0xFF;
      int second = bytes[1] & 0xFF;
      return first == 10
          || first == 172 && second >= 16 && second <= 31
          || first == 192 && second == 168
          || first == 169 && second == 254
          || first == 100 && second >= 64 && second <= 127;
    }
    if (address instanceof Inet6Address) {
      int first = bytes[0] & 0xFF;
      int second = bytes[1] & 0xFF;
      return (first & 0xFE) == 0xFC || first == 0xFE && (second & 0xC0) == 0x80;
    }
    return false;
  }
}
