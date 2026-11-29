package art.arcane.adapt.pack.link;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.UnknownHostException;

import static org.assertj.core.api.Assertions.assertThat;

class PrivateNetworksTest {
  @ParameterizedTest
  @ValueSource(strings = {
      "0.0.0.0",
      "127.0.0.0", "127.0.0.1", "127.255.255.255",
      "10.0.0.0", "10.99.0.7", "10.255.255.255",
      "172.16.0.0", "172.20.1.1", "172.31.255.255",
      "192.168.0.0", "192.168.1.20", "192.168.255.255",
      "169.254.0.0", "169.254.169.254", "169.254.255.255",
      "100.64.0.0", "100.100.1.1", "100.127.255.255",
      "::", "::1",
      "fc00::", "fd12:3456:789a::1", "fdff:ffff:ffff:ffff:ffff:ffff:ffff:ffff",
      "fe80::", "fe80::1%1", "febf:ffff:ffff:ffff:ffff:ffff:ffff:ffff",
      "::ffff:10.0.0.1", "::ffff:192.168.1.1"
  })
  void privateAndLocalAddressesArePrivate(String address) throws UnknownHostException {
    assertThat(PrivateNetworks.contains(InetAddress.getByName(address))).isTrue();
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "1.1.1.1", "8.8.8.8", "203.0.113.9",
      "9.255.255.255", "11.0.0.0",
      "126.255.255.255", "128.0.0.0",
      "172.15.255.255", "172.32.0.0",
      "192.167.255.255", "192.169.0.0",
      "169.253.255.255", "169.255.0.0",
      "100.63.255.255", "100.128.0.0",
      "2001:4860:4860::8888", "2606:4700::1111",
      "fbff:ffff:ffff:ffff:ffff:ffff:ffff:ffff", "fec0::",
      "::2", "::ffff:8.8.8.8"
  })
  void publiclyRoutableAddressesAreNotPrivate(String address) throws UnknownHostException {
    assertThat(PrivateNetworks.contains(InetAddress.getByName(address))).isFalse();
  }

  @Test
  void anUnknownAddressIsNotPrivate() {
    assertThat(PrivateNetworks.contains(null)).isFalse();
  }
}
