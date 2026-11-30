package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Lancer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Kinetics leading Axes: Splitting Smash, Timber Quake and Pinning Sunder. */
class AxesPairsTest {
  private static final int Y = SignatureBench.Y;
  private static final Id OAK_LOG = Id.minecraft("oak_log");

  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "axes", SkillAxes.class);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void splittingSmashThrowsAlongYourFacingAndSunders() {
    k.learn(AbilitySlot.FIRST, 1, SplittingSmash.class);
    k.holdMace();
    k.bench.player.inventory().setOffHand(FakeItem.tool("iron_axe", 250));
    FakeLiving zombie = k.zombie(1.5D, 0.5D);

    k.smash(zombie, 4F);

    assertThat(zombie.velocity().z()).isGreaterThan(0.5D);
    assertThat(zombie.modifiers(Attributes.ARMOR)).isNotEmpty();
  }

  @Test
  void splittingSmashNeedsAnAxeInTheOffHand() {
    k.learn(AbilitySlot.FIRST, 3, SplittingSmash.class);
    k.holdMace();
    FakeLiving zombie = k.zombie(1.5D, 0.5D);

    k.smash(zombie, 4F);

    assertThat(zombie.velocity().lengthSquared()).isZero();
  }

  @Test
  void timberQuakeShakesTheTreeIntoYourInventoryUpToTheCap() {
    k.learn(AbilitySlot.SECOND, 1, TimberQuake.class);
    k.holdMace();
    for (int y = Y; y < Y + 10; y++) {
      k.bench.world.set(1, y, 0, "oak_log");
    }
    k.bench.world.set(2, Y + 1, 0, "oak_leaves");

    k.smash(k.zombie(0.5D, 2.5D), 4F);

    assertThat(k.bench.count(OAK_LOG)).isEqualTo(8);
    assertThat(k.bench.world.blockAt(1, Y + 7, 0).isAir()).isTrue();
    assertThat(k.bench.world.blockAt(1, Y + 8, 0).type()).isEqualTo(OAK_LOG);
    assertThat(k.bench.world.blockAt(2, Y + 1, 0).isAir()).isTrue();
  }

  @Test
  void timberQuakeNeedsATree() {
    k.learn(AbilitySlot.SECOND, 1, TimberQuake.class);
    k.holdMace();

    k.smash(k.zombie(0.5D, 2.5D), 4F);

    assertThat(k.bench.player.heardSounds()).isEmpty();
  }

  @Test
  void pinningSunderCracksArmorOnAPin() {
    k.learn(AbilitySlot.THIRD, 1, PinningSunder.class);
    k.bench.upgrade("kinetics", Lancer.class, 1);
    k.holdSpear();
    k.bench.player.inventory().setOffHand(FakeItem.tool("iron_axe", 250));
    FakeLiving zombie = k.zombie(0.5D, 4.5D);

    k.bench.kit.hit(k.bench.player, zombie, 4D, false);

    assertThat(zombie.modifiers(Attributes.ARMOR)).isNotEmpty();
  }

  @Test
  void pinningSunderSkipsAHitOutsideThePinBand() {
    k.learn(AbilitySlot.THIRD, 1, PinningSunder.class);
    k.bench.upgrade("kinetics", Lancer.class, 1);
    k.holdSpear();
    k.bench.player.inventory().setOffHand(FakeItem.tool("iron_axe", 250));
    FakeLiving zombie = k.zombie(1.5D, 0.5D);

    k.bench.kit.hit(k.bench.player, zombie, 4D, false);

    assertThat(zombie.modifiers(Attributes.ARMOR)).isEmpty();
  }
}
