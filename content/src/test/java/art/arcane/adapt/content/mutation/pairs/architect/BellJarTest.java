package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeClouds;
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
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Brewing, second ability: Bell Jar drops a glass ring over a thrown potion's splash. */
class BellJarTest {
  private static final int Y = SignatureBench.Y;
  private static final int CZ = 12;
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id SPEED = Id.minecraft("speed");

  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "brewing", SkillBrewing.class);
    rig.bench.platform.host().effect(SLOWNESS, EffectCategory.HARMFUL, false);
    rig.bench.platform.host().effect(SPEED, EffectCategory.BENEFICIAL, false);
    for (int x = -10; x <= 10; x++) {
      for (int z = -2; z <= CZ + 10; z++) {
        rig.block(x, Y - 1, z, "stone");
      }
    }
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  private BellJar learn(int level) {
    return rig.learn(AbilitySlot.SECOND, level, BellJar.class);
  }

  private FakeItem potion(String type, Id effect) {
    FakeItem potion = FakeItem.of(type);
    potion.setPotionContents(PotionContents.EMPTY.withCustomEffects(List.of(EffectInstance.of(effect, 200, 0))));
    return potion;
  }

  private FakeProjectile thrown(String type, double x, double z) {
    FakeProjectile potion = rig.bench.world.add(new FakeProjectile(Id.minecraft(type), new Loc(rig.bench.world, x, Y, z)));
    potion.setShooter(rig.bench.player);
    return potion;
  }

  private void splash(double x, double z, Id effect) {
    FakeItem item = potion("splash_potion", effect);
    rig.bench.adapt.post(new PotionSplashEvent(thrown("splash_potion", x, z), item, List.of(EffectInstance.of(effect, 200, 0)), Map.of()));
  }

  private boolean glass(int x, int z) {
    return rig.bench.world.blockAt(x, Y, z).type().path().endsWith("glass");
  }

  private boolean wall(int x, int z) {
    return glass(x, z) && rig.bench.world.blockAt(x, Y + 1, z).type().path().endsWith("glass")
        && rig.bench.world.blockAt(x, Y + 2, z).type().path().endsWith("glass");
  }

  private double flat(FakeLiving mob) {
    double dx = mob.location().x() - 0.5D;
    double dz = mob.location().z() - (CZ + 0.5D);
    return Math.sqrt((dx * dx) + (dz * dz));
  }

  @Test
  void aSplashRaisesAGlassRingThreeHighAtTheSplashRadius() {
    learn(1);

    splash(0.5D, CZ + 0.5D, SLOWNESS);

    assertThat(wall(4, CZ)).isTrue();
    assertThat(wall(-4, CZ)).isTrue();
    assertThat(wall(0, CZ + 4)).isTrue();
    assertThat(rig.bench.world.blockAt(4, Y + 3, CZ).isAir()).isTrue();
    assertThat(rig.bench.world.blockAt(0, Y, CZ).isAir()).isTrue();
  }

  @Test
  void theGlassTakesTheStainNearestThePotion() {
    assertThat(BellJar.glass(Rgb.of(0xB02E26))).isEqualTo(Id.minecraft("red_stained_glass"));
    assertThat(BellJar.glass(Rgb.of(0x3C44AA))).isEqualTo(Id.minecraft("blue_stained_glass"));
    assertThat(BellJar.glass(null)).isEqualTo(Id.minecraft("tinted_glass"));
  }

  @Test
  void mobsInsideAreHeldForTheLevelTime() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(rig.bench.world, 1.5D, Y, CZ + 0.5D);

    splash(0.5D, CZ + 0.5D, SLOWNESS);
    zombie.teleport(new Loc(rig.bench.world, 8.5D, Y, CZ + 0.5D), TeleportCause.PLUGIN);
    rig.bench.advance(5);
    assertThat(flat(zombie)).isLessThanOrEqualTo(3.5D + 1.0E-6D);

    rig.bench.advance(125);
    zombie.teleport(new Loc(rig.bench.world, 8.5D, Y, CZ + 0.5D), TeleportCause.PLUGIN);
    rig.bench.advance(10);
    assertThat(flat(zombie)).isGreaterThan(7D);
    assertThat(glass(4, CZ)).isFalse();
  }

  @Test
  void aHigherLevelHoldsLonger() {
    learn(2);
    FakeLiving zombie = MutationKit.zombie(rig.bench.world, 1.5D, Y, CZ + 0.5D);

    splash(0.5D, CZ + 0.5D, SLOWNESS);
    rig.bench.advance(130);
    zombie.teleport(new Loc(rig.bench.world, 8.5D, Y, CZ + 0.5D), TeleportCause.PLUGIN);
    rig.bench.advance(5);

    assertThat(flat(zombie)).isLessThanOrEqualTo(3.5D + 1.0E-6D);
    assertThat(glass(4, CZ)).isTrue();
  }

  @Test
  void aLingeringCloudInsideKeepsItsRadiusAndLastsLonger() {
    learn(1);
    try (FakeClouds clouds = FakeClouds.install()) {
      Loc at = new Loc(rig.bench.world, 0.5D, Y, CZ + 0.5D);
      FakeItem item = potion("lingering_potion", SLOWNESS);
      EntityRef cloud = clouds.spawnCloud(at, item.potionContents().orElseThrow(), 3D, 600, rig.bench.player);

      rig.bench.adapt.post(new LingeringPotionSplashEvent(thrown("lingering_potion", 0.5D, CZ + 0.5D), item, cloud));

      assertThat(clouds.radiusPerTick(cloud)).isZero();
      assertThat(clouds.durationTicks(cloud)).isEqualTo(900);
      assertThat(wall(3, CZ)).isTrue();
    }
  }

  @Test
  void aHarmfulSplashLandsOnceMoreAtHalfDurationOnHostilesInside() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(rig.bench.world, 1.5D, Y, CZ + 0.5D);
    FakeLiving outside = MutationKit.zombie(rig.bench.world, 8.5D, Y, CZ + 0.5D);

    splash(0.5D, CZ + 0.5D, SLOWNESS);
    rig.bench.advance(59);
    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();

    rig.bench.advance(2);
    assertThat(zombie.hasEffect(SLOWNESS)).isTrue();
    assertThat(zombie.effect(SLOWNESS).durationTicks()).isLessThanOrEqualTo(100);
    assertThat(outside.hasEffect(SLOWNESS)).isFalse();

    zombie.removeEffect(SLOWNESS);
    rig.bench.advance(60);
    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void aHelpfulSplashIsNotLandedAgain() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(rig.bench.world, 1.5D, Y, CZ + 0.5D);

    splash(0.5D, CZ + 0.5D, SPEED);
    rig.bench.advance(61);

    assertThat(wall(4, CZ)).isTrue();
    assertThat(zombie.hasEffect(SPEED)).isFalse();
  }

  @Test
  void noGlassWithinTwoBlocksOfAnyPlayer() {
    learn(1);
    rig.bench.platform.player("Other", 4.5D, Y, CZ + 0.5D);

    splash(0.5D, CZ + 0.5D, SLOWNESS);

    for (int x = 3; x <= 5; x++) {
      for (int z = CZ - 1; z <= CZ + 1; z++) {
        assertThat(glass(x, z)).isFalse();
      }
    }
    assertThat(wall(-4, CZ)).isTrue();
  }

  @Test
  void aSplashNearTheThrowerShrinksTheRingAwayFromThem() {
    learn(1);
    rig.bench.player.teleport(new Loc(rig.bench.world, 0.5D, Y, CZ + 5.5D), TeleportCause.PLUGIN);

    splash(0.5D, CZ + 0.5D, SLOWNESS);

    assertThat(wall(2, CZ)).isTrue();
    assertThat(glass(4, CZ)).isFalse();
    for (int x = -3; x <= 3; x++) {
      for (int z = CZ + 3; z <= CZ + 8; z++) {
        assertThat(glass(x, z)).isFalse();
      }
    }
  }

  @Test
  void bossesAndFliersAreNotHeld() {
    learn(1);
    FakeLiving phantom = new FakeLiving(Id.minecraft("phantom"), new Loc(rig.bench.world, 1.5D, Y, CZ + 0.5D));
    phantom.setGravity(false);
    rig.bench.world.add(phantom);

    splash(0.5D, CZ + 0.5D, SLOWNESS);
    phantom.teleport(new Loc(rig.bench.world, 8.5D, Y, CZ + 0.5D), TeleportCause.PLUGIN);
    rig.bench.advance(10);

    assertThat(flat(phantom)).isGreaterThan(7D);
  }

  @Test
  void aSecondThrowOnCooldownRaisesNothing() {
    learn(1);
    splash(0.5D, CZ + 0.5D, SLOWNESS);

    splash(0.5D, 20.5D, SLOWNESS);

    assertThat(glass(4, 20)).isFalse();
    assertThat(wall(4, CZ)).isTrue();
  }

  @Test
  void brokenGlassDropsNothingAndARestartClearsTheRing() {
    learn(1);
    splash(0.5D, CZ + 0.5D, SLOWNESS);
    BlockRef pane = rig.bench.world.blockAt(4, Y, CZ);

    BlockBreakEvent broken = rig.bench.adapt.post(new BlockBreakEvent(rig.bench.player, pane, true, 0));
    assertThat(broken.dropItems()).isFalse();

    rig.bench.restart();
    assertThat(glass(4, CZ + 1)).isFalse();
    assertThat(glass(-4, CZ)).isFalse();
  }
}
