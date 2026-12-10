package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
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

/** Ranged leading Brewing, second ability: Shattering Shot breaks a thrown potion in the air with a wider cloud. */
class ShatteringShotTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id SPLASH = Id.minecraft("splash_potion");

  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeProjectile potion;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillBrewing.class));
    archery = new Archery(bench);
    bench.platform.host().potion(SLOWNESS, EffectInstance.of(SLOWNESS, 400, 0));
    bench.platform.host().effect(SLOWNESS, EffectCategory.HARMFUL, false);
    Loc eye = bench.player.eyeLocation();
    potion = bench.world.add(new FakeProjectile(SPLASH, eye.add(0D, 0D, 1D)));
    FakeItem item = new FakeItem(SPLASH, 1);
    item.setPotionContents(PotionContents.of(SLOWNESS));
    potion.setItem(item);
    zombie = MutationKit.zombie(bench.world, 0.5D, eye.y() - 1.62D, eye.z() + 6D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anArrowThroughAThrownPotionBurstsItWiderThanASplash() {
    bench.ability("ranged", "brewing", AbilitySlot.SECOND, 1);
    ShatteringShot shot = bench.handler("ranged", "brewing", AbilitySlot.SECOND, ShatteringShot.class);

    archery.loose();
    shot.onTick();
    bench.advance(2);

    assertThat(potion.isValid()).isFalse();
    assertThat(zombie.hasEffect(SLOWNESS)).isTrue();
  }

  @Test
  void anArrowThatPassesThePotionBetweenTwoSweepsStillBurstsIt() {
    bench.ability("ranged", "brewing", AbilitySlot.SECOND, 1);
    ShatteringShot shot = bench.handler("ranged", "brewing", AbilitySlot.SECOND, ShatteringShot.class);
    potion.moveTo(potion.location().add(0D, 0D, 5D));

    FakeProjectile arrow = archery.loose();
    shot.onTick();
    bench.advance(1);
    arrow.moveTo(arrow.location().add(0D, 0D, 9D));
    shot.onTick();
    bench.advance(2);

    assertThat(potion.isValid()).isFalse();
    assertThat(zombie.hasEffect(SLOWNESS)).isTrue();
  }

  @Test
  void anArrowThatCrossesAPotionAndHitsABlockInTheSameTickStillBurstsIt() {
    bench.ability("ranged", "brewing", AbilitySlot.SECOND, 1);
    ShatteringShot shot = bench.handler("ranged", "brewing", AbilitySlot.SECOND, ShatteringShot.class);
    potion.moveTo(potion.location().add(0D, 0D, 5D));
    BlockPos wall = potion.location().add(0D, 0D, 5D).position().toBlockPos();
    bench.world.set(wall.x(), wall.y(), wall.z(), "stone");

    FakeProjectile arrow = archery.loose();
    shot.onTick();
    bench.advance(1);
    assertThat(potion.isValid()).isTrue();
    archery.hitBlock(arrow, wall, BlockFace.NORTH);
    arrow.setInBlock(true);
    shot.onTick();
    bench.advance(2);

    assertThat(potion.isValid()).isFalse();
    assertThat(zombie.hasEffect(SLOWNESS)).isTrue();
  }

  @Test
  void aPiercingArrowCanBurstAPotionAfterHittingAnEntity() {
    bench.ability("ranged", "brewing", AbilitySlot.SECOND, 1);
    ShatteringShot shot = bench.handler("ranged", "brewing", AbilitySlot.SECOND, ShatteringShot.class);
    potion.moveTo(potion.location().add(0D, 0D, 5D));
    FakeLiving firstTarget = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);

    FakeProjectile arrow = archery.loose();
    arrow.moveTo(arrow.location().add(0D, 0D, 1.5D));
    bench.adapt.post(new ProjectileHitEvent(arrow, firstTarget, null, null));
    assertThat(potion.isValid()).isTrue();

    arrow.moveTo(arrow.location().add(0D, 0D, 4.5D));
    shot.onTick();
    bench.advance(2);

    assertThat(potion.isValid()).isFalse();
    assertThat(zombie.hasEffect(SLOWNESS)).isTrue();
  }

  @Test
  void aPotionFarFromTheArrowFliesOn() {
    bench.ability("ranged", "brewing", AbilitySlot.SECOND, 3);
    ShatteringShot shot = bench.handler("ranged", "brewing", AbilitySlot.SECOND, ShatteringShot.class);
    potion.moveTo(potion.location().add(10D, 0D, 0D));

    archery.loose();
    shot.onTick();
    bench.advance(2);

    assertThat(potion.isValid()).isTrue();
  }

  @Test
  void withoutTheAbilityNoArrowIsWatched() {
    bench.kit.mutate("ranged", "brewing");
    ShatteringShot shot = bench.handler("ranged", "brewing", AbilitySlot.SECOND, ShatteringShot.class);

    archery.loose();

    assertThat(shot.hasTickDemand()).isFalse();
  }
}
