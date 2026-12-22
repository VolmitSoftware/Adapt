package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.content.adaptation.brewing.EffectOwners;
import art.arcane.adapt.content.adaptation.ranged.RangedPinningShot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** The shared helpers in the Ranged pair kit: launcher draws, full-draw arrows and owned splashes. */
class RangedPairKitHooksTest {
  private static final Id POISON = Id.minecraft("poison");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillKinetics.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void drawingLauncherCoversBowsAndCrossbowsBeingUsed() {
    assertThat(ArrowShots.drawingLauncher(bench.player)).isFalse();

    bench.player.setActiveItem(new FakeItem(ArrowShots.CROSSBOW, 1));
    assertThat(ArrowShots.drawingLauncher(bench.player)).isTrue();
    assertThat(ArrowShots.drawing(bench.player)).isFalse();

    bench.player.setActiveItem(new FakeItem(ArrowShots.BOW, 1));
    assertThat(ArrowShots.drawingLauncher(bench.player)).isTrue();
  }

  @Test
  void raiseToFullDrawSpeedsASlowArrowButNeverSlowsAFastOne() {
    FakeProjectile slow = arrow(new Vec3(0D, 0D, 1D));
    FakeProjectile fast = arrow(new Vec3(0D, 0D, 4D));

    ArrowShots.raiseToFullDraw(slow, 3D, true);
    ArrowShots.raiseToFullDraw(fast, 3D, false);

    assertThat(slow.velocity().length()).isCloseTo(3D, within(1.0E-9D));
    assertThat(slow.isCritical()).isTrue();
    assertThat(fast.velocity().length()).isCloseTo(4D, within(1.0E-9D));
    assertThat(fast.isCritical()).isFalse();
  }

  @Test
  void splashRecordsTheThrowerAsOwnerOfALastingHarmfulEffect() {
    bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 1.5D);
    RangedPinningShot owner = PairAbility.owned(RangedPinningShot.ID, RangedPinningShot.class);

    int reached = PotionDoses.splash(owner, bench.player, zombie.location(), List.of(EffectInstance.of(POISON, 200, 0)),
        4D, 1D, (LivingRef living) -> false);

    assertThat(reached).isEqualTo(1);
    assertThat(zombie.effect(POISON)).isNotNull();
    assertThat(EffectOwners.owner(zombie, POISON)).isEqualTo(bench.player.uuid());
    assertThat(EffectOwners.chain(zombie, POISON)).isZero();
  }

  private FakeProjectile arrow(Vec3 velocity) {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(ArrowShots.ARROW, bench.player.eyeLocation()));
    arrow.setShooter(bench.player);
    arrow.setVelocity(velocity);
    return arrow;
  }
}
