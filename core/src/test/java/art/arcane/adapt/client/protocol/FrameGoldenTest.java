package art.arcane.adapt.client.protocol;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the wire bytes of every frame. A failure here means the protocol changed: rewrite the vectors under
 * {@code client-protocol/} on purpose and raise {@link ClientProtocol#VERSION}. The {@code -v8} vectors pin what a
 * session of {@link ClientProtocol#MIN_VERSION} reads, and must not change while that version is served.
 */
class FrameGoldenTest {
  @Test
  void serverFramesMatchTheirGoldenBytes() throws Exception {
    for (Map.Entry<String, ServerFrame> sample : FrameSamples.server().entrySet()) {
      byte[] golden = golden(sample.getKey());
      assertThat(hex(FrameCodec.encodeServer(sample.getValue(), ClientProtocol.VERSION))).as(sample.getKey()).isEqualTo(hex(golden));
      assertThat(FrameCodec.decodeServer(golden, ClientProtocol.VERSION)).as(sample.getKey()).isEqualTo(sample.getValue());
    }
  }

  @Test
  void anOlderSessionGetsTheFramesOfItsOwnVersionWithoutMasterworkState() throws Exception {
    for (Map.Entry<String, ServerFrame> sample : FrameSamples.minVersion().entrySet()) {
      byte[] golden = golden(sample.getKey());
      String current = sample.getKey().replace("-v8", "");
      assertThat(hex(FrameCodec.encodeServer(FrameSamples.server().get(current), ClientProtocol.MIN_VERSION)))
          .as(sample.getKey()).isEqualTo(hex(golden));
      assertThat(FrameCodec.decodeServer(golden, ClientProtocol.MIN_VERSION)).as(sample.getKey()).isEqualTo(sample.getValue());
    }
  }

  @Test
  void clientFramesMatchTheirGoldenBytes() throws Exception {
    for (Map.Entry<String, ClientFrame> sample : FrameSamples.client().entrySet()) {
      byte[] golden = golden(sample.getKey());
      assertThat(hex(FrameCodec.encodeClient(sample.getValue()))).as(sample.getKey()).isEqualTo(hex(golden));
      assertThat(FrameCodec.decodeClient(golden)).as(sample.getKey()).isEqualTo(sample.getValue());
    }
  }

  @Test
  void serversKeepTheOriginalNoticeBytesForEveryOlderClientVersion() throws Exception {
    ServerFrame.HudPublish legacy = (ServerFrame.HudPublish) FrameSamples.server().get("server-hud-publish");
    ServerFrame.HudPublish rich = new ServerFrame.HudPublish(legacy.purpose(), legacy.priority(), legacy.ttlMillis(),
        legacy.slots(), legacy.text(), "{\"translate\":\"item.minecraft.potion.effect.swiftness\"}");
    byte[] oldBytes = golden("server-hud-publish-v15");
    for (int version = ClientProtocol.MIN_VERSION; version < ClientProtocol.HUD_COMPONENT_VERSION; version++) {
      assertThat(FrameCodec.encodeServer(rich, version)).containsExactly(oldBytes);
      assertThat(FrameCodec.decodeServer(oldBytes, version)).isEqualTo(legacy);
    }
    int current = ClientProtocol.HUD_COMPONENT_VERSION;
    assertThat(FrameCodec.decodeServer(FrameCodec.encodeServer(rich, current), current)).isEqualTo(rich);
  }

  private static byte[] golden(String name) throws IOException {
    try (InputStream in = FrameGoldenTest.class.getResourceAsStream("/client-protocol/" + name + ".hex")) {
      assertThat(in).as("golden vector " + name).isNotNull();
      String text = new String(in.readAllBytes(), StandardCharsets.US_ASCII).replaceAll("\\s+", "");
      return HexFormat.of().parseHex(text);
    }
  }

  private static String hex(byte[] bytes) {
    return HexFormat.of().formatHex(bytes);
  }
}
