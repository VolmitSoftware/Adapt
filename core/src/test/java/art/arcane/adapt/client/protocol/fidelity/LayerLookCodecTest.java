package art.arcane.adapt.client.protocol.fidelity;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.client.protocol.ClientProtocolException;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LayerLookCodecTest {
  @Test
  void anInsetLayerKeepsItsTextureOverTheWire() throws ClientProtocolException {
    FxFrame.Layer frame = new FxFrame.Layer(7, Id.adapt("golemancy/filigree"), 0, FxFrame.NO_COLOR, null, 0,
        LayerLook.inset(LayerLook.Anchor.CHEST, Id.adapt("fx/golem_filigree"), 0xFFFFFFFF));

    assertThat(FxFrameCodec.decode(FxFrameCodec.encode(frame))).isEqualTo(frame);
  }

  @Test
  void anItemLayerKeepsItsDeclaredItemOverTheWire() throws ClientProtocolException {
    FxFrame.Layer frame = new FxFrame.Layer(7, Id.adapt("taming/barbs"), 3, FxFrame.NO_COLOR, null, 0,
        LayerLook.item(LayerLook.Anchor.BACK, Id.minecraft("arrow")).withCount());

    assertThat(FxFrameCodec.decode(FxFrameCodec.encode(frame))).isEqualTo(frame);
  }
}
