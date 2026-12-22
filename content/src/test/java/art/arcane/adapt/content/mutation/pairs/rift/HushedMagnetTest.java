package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.upgraded.PocketRealm;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Stealth, second ability: Hushed Magnet pulls drops without a sound. */
class HushedMagnetTest {
  private static final Id COBBLESTONE = Id.minecraft("cobblestone");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillStealth.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void sneakingPullsADropIntoTheInventoryWithoutASound() {
    HushedMagnet magnet = learn(1);
    drop(4.5D);

    pulse(magnet);

    assertThat(bench.player.inventory().contains(COBBLESTONE, 1)).isTrue();
    assertThat(bench.player.heardSounds()).isEmpty();
  }

  @Test
  void theFirstLevelLeavesWhatYouCannotCarryOnTheGround() {
    HushedMagnet magnet = learn(1);
    fillInventory();
    FakeItemEntity drop = drop(2.5D);

    pulse(magnet);

    assertThat(drop.isValid()).isTrue();
    assertThat(bench.player.enderChest().contains(COBBLESTONE, 1)).isFalse();
  }

  @Test
  void fromTheSecondLevelWhatYouCannotCarryGoesToTheEnderChest() {
    HushedMagnet magnet = learn(2);
    fillInventory();
    FakeItemEntity drop = drop(2.5D);

    pulse(magnet);

    assertThat(drop.isValid()).isFalse();
    assertThat(bench.player.enderChest().contains(COBBLESTONE, 1)).isTrue();
  }

  @Test
  void theTopLevelReachesFartherThanTheFirst() {
    HushedMagnet magnet = learn(1);
    FakeItemEntity far = drop(11.5D);

    pulse(magnet);
    assertThat(far.isValid()).isTrue();

    bench.kit.learn("rift", "stealth", AbilitySlot.SECOND, 3);
    pulse(magnet);
    assertThat(far.isValid()).isFalse();
  }

  @Test
  void withoutAVoidMagnetNothingIsPulled() {
    bench.ability("rift", "stealth", AbilitySlot.SECOND, 3);
    HushedMagnet magnet = bench.handler("rift", "stealth", AbilitySlot.SECOND, HushedMagnet.class);
    FakeItemEntity drop = drop(2.5D);

    pulse(magnet);

    assertThat(drop.isValid()).isTrue();
  }

  @Test
  void standingUpStopsThePull() {
    HushedMagnet magnet = learn(3);
    FakeItemEntity drop = drop(2.5D);

    magnet.onTick();
    bench.advance(2);

    assertThat(drop.isValid()).isTrue();
  }

  private HushedMagnet learn(int level) {
    bench.ability("rift", "stealth", AbilitySlot.SECOND, level);
    bench.upgrade("rift", PocketRealm.class, 1);
    return bench.handler("rift", "stealth", AbilitySlot.SECOND, HushedMagnet.class);
  }

  private void pulse(HushedMagnet magnet) {
    bench.player.setSneaking(true);
    magnet.onTick();
    bench.advance(2);
  }

  private FakeItemEntity drop(double x) {
    return (FakeItemEntity) bench.world.dropItem(new Vec3(x, SignatureBench.Y, 0.5D), FakeItem.of("cobblestone"));
  }

  private void fillInventory() {
    for (int slot = 0; slot < 36; slot++) {
      FakeItem dirt = FakeItem.of("dirt");
      dirt.setAmount(dirt.maxStackSize());
      bench.player.inventory().setItem(slot, dirt);
    }
  }
}
