package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ExcavationPairFxTest {
  @Test
  void mudLumpIsAMudBlockOnTheChestForAsLongAsTheFocusWaits() {
    ExcavationFidelity.cueId("mud_lump");
    assertThat(LayerLook.of(ExcavationFidelity.cueId("mud_lump")))
        .isEqualTo(LayerLook.item(LayerLook.Anchor.CHEST, Id.minecraft("mud")));
    assertThat(MudClod.lumpTicks(6000L)).isEqualTo(120);
    assertThat(MudClod.lumpTicks(10L)).isEqualTo(1);
  }

  @Test
  void hangingColumnIsSixTenthsAcrossAndShrinksToNothing() {
    Transform full = HangingLaunch.columnPose(2.4D);
    assertThat(full.scale()).isEqualTo(new Vec3(0.6D, 2.4D, 0.6D));
    assertThat(full.translation()).isEqualTo(new Vec3(-0.3D, 0D, -0.3D));
    assertThat(HangingLaunch.columnPose(0D).scale().y()).isLessThan(0.01D);
  }

  @Test
  void plainClotLandsOnTheNextMobOnTickEight() {
    Vec3 path = new Vec3(4D, 0D, 3D);
    assertThat(PlagueClods.clotAt(path, PlagueClods.CLOT_FLIGHT)).isEqualTo(path);
    assertThat(PlagueClods.clotAt(path, PlagueClods.CLOT_FLIGHT / 2).y()).isCloseTo(PlagueClods.CLOT_LIFT, within(1.0E-9D));
  }
}
