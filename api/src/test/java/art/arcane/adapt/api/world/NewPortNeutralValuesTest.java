package art.arcane.adapt.api.world;

import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Rgb;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The NONE ports of the platform-refs-ports lane answer neutral values, and the value types hold their rules. */
class NewPortNeutralValuesTest {
  @Test
  void portsWithoutAnEngineAreNone() {
    assertThat(EntitySnapshotPort.current()).isSameAs(EntitySnapshotPort.NONE);
    assertThat(CloudPort.current()).isSameAs(CloudPort.NONE);
    assertThat(ItemComponentPort.current()).isSameAs(ItemComponentPort.NONE);
    assertThat(FireworkPort.current()).isSameAs(FireworkPort.NONE);
    assertThat(FallingBlockPort.current()).isSameAs(FallingBlockPort.NONE);
  }

  @Test
  void nonePortsAreNeutral() {
    assertThat(EntitySnapshotPort.NONE.available()).isFalse();
    assertThat(EntitySnapshotPort.NONE.capture(null, true)).isNull();
    assertThat(EntitySnapshotPort.NONE.spawn(new byte[0], null, true)).isNull();
    assertThat(CloudPort.NONE.available()).isFalse();
    assertThat(CloudPort.NONE.radius(null)).isZero();
    assertThat(CloudPort.NONE.durationTicks(null)).isZero();
    assertThat(CloudPort.NONE.contents(null)).isSameAs(PotionContents.EMPTY);
    assertThat(CloudPort.NONE.spawnCloud(null, PotionContents.EMPTY, 3.0D, 100, null)).isNull();
    assertThat(ItemComponentPort.NONE.blocksAttacks(null, ItemComponentPort.BlocksAttacksSpec.SHIELD)).isFalse();
    assertThat(ItemComponentPort.NONE.chargedProjectiles(null)).isEmpty();
    assertThat(ItemComponentPort.NONE.setChargedProjectiles(null, List.of())).isFalse();
    assertThat(FireworkPort.NONE.rocket(1, List.of())).isNull();
    assertThat(FireworkPort.NONE.launch(null, null, null, null)).isNull();
    assertThat(FallingBlockPort.NONE.spawn(null, null, false, false)).isNull();
    assertThat(UseTimePort.NONE.setUseRemaining(null, 1)).isFalse();
    assertThat(UseTimePort.NONE.stampUseEffects(null, 1.0D, true)).isFalse();
    UseTimePort.NONE.clearUseEffects(null);
    assertThat(MerchantPort.NONE.restock(null)).isFalse();
    assertThat(MerchantPort.NONE.forgetGossip(null, null)).isFalse();
    assertThat(DestroySpeedPort.NONE.onHarvestCheck((player, state) -> true)).isNotNull();
  }

  @Test
  void blocksAttacksSpecClampsItsNumbers() {
    ItemComponentPort.BlocksAttacksSpec spec = new ItemComponentPort.BlocksAttacksSpec(-1.0F, -2.0F, 3.0F, 400.0F);

    assertThat(spec.blockDelaySeconds()).isZero();
    assertThat(spec.disableCooldownScale()).isZero();
    assertThat(spec.damageFactor()).isEqualTo(1.0F);
    assertThat(spec.horizontalAngle()).isEqualTo(180.0F);
  }

  @Test
  void burstCopiesItsColours() {
    List<Rgb> colors = new ArrayList<>(List.of(new Rgb(255, 0, 0)));
    FireworkPort.Burst burst = new FireworkPort.Burst(FireworkPort.Shape.STAR, colors, List.of(), true, false);
    colors.clear();

    assertThat(burst.colors()).containsExactly(new Rgb(255, 0, 0));
    assertThatThrownBy(() -> new FireworkPort.Burst(null, List.of(), List.of(), false, false))
        .isInstanceOf(NullPointerException.class);
  }
}
