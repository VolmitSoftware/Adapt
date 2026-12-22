package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/**
 * Rift leading Pickaxe, second ability: with a pickaxe in the main hand, a pearl thrown from the off hand mines the ore
 * it strikes, and its vein, instead of carrying you.
 */
class OreTaglockTest {
  private static final Id IRON_ORE = Id.minecraft("iron_ore");
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillPickaxes.class));
    bench.player.holding(new FakeItem(Id.minecraft("iron_pickaxe"), 1));
    bench.player.inventory().setOffHand(new FakeItem(Id.minecraft("ender_pearl"), 16));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anOffHandPearlWithAPickaxeOutMinesTheVeinAndDoesNotTeleport() {
    learn(1);
    assertThat(bench.handler("rift", "pickaxe", AbilitySlot.SECOND, OreTaglock.class)).isNotNull();
    vein(10, 6);
    Loc origin = bench.player.location();

    FakeProjectile pearl = thrown();
    ProjectileHitEvent hit = strike(pearl, 10);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(pearl.isValid()).isFalse();
    assertThat(bench.player.location()).isEqualTo(origin);
    assertThat(bench.count(IRON_ORE)).isEqualTo(5);
    assertThat(bench.world.blockAt(0, Y, 10).isAir()).isTrue();
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void noTagIsNeededBeforeTheThrow() {
    learn(1);
    vein(8, 1);

    assertThat(strike(thrown(), 8).isCancelled()).isTrue();
    assertThat(bench.count(IRON_ORE)).isEqualTo(1);
  }

  @Test
  void aMainHandPearlThatHitsAnOreTeleportsNormally() {
    learn(3);
    vein(8, 1);
    bench.player.holding(new FakeItem(Id.minecraft("ender_pearl"), 16));
    bench.player.inventory().setOffHand(new FakeItem(Id.minecraft("iron_pickaxe"), 1));

    assertThat(strike(thrown(), 8).isCancelled()).isFalse();
    assertThat(bench.world.blockAt(0, Y, 8).type()).isEqualTo(IRON_ORE);
  }

  @Test
  void aPearlThrownWhileFallingTeleportsNormally() {
    learn(3);
    vein(8, 1);
    bench.player.setFallDistance(4F);

    assertThat(strike(thrown(), 8).isCancelled()).isFalse();
    assertThat(bench.world.blockAt(0, Y, 8).type()).isEqualTo(IRON_ORE);
  }

  @Test
  void aPearlThrownWhileBurningTeleportsNormally() {
    learn(3);
    vein(8, 1);
    bench.player.setFireTicks(40);

    assertThat(strike(thrown(), 8).isCancelled()).isFalse();
    assertThat(bench.world.blockAt(0, Y, 8).type()).isEqualTo(IRON_ORE);
  }

  @Test
  void theTopLevelTakesUpToFourteenBlocksOfTheVein() {
    learn(3);
    for (int x = -1; x <= 3; x++) {
      for (int y = Y; y <= Y + 2; y++) {
        bench.world.set(x, y, 10, "iron_ore");
      }
    }
    bench.world.set(0, Y + 3, 10, "iron_ore");

    strike(thrown(), 10);

    assertThat(bench.count(IRON_ORE)).isEqualTo(14);
  }

  @Test
  void anOrePastTheRangeLetsThePearlLandNormally() {
    learn(1);
    vein(28, 1);

    assertThat(strike(thrown(), 28).isCancelled()).isFalse();
    assertThat(bench.world.blockAt(0, Y, 28).type()).isEqualTo(IRON_ORE);
  }

  @Test
  void aPickaxeThatCannotMineTheOreLetsThePearlLandNormally() {
    learn(3);
    vein(8, 1);
    bench.player.holding(new FakeItem(Id.of("othermod", "flint_pickaxe"), 1));

    assertThat(strike(thrown(), 8).isCancelled()).isFalse();
    assertThat(bench.world.blockAt(0, Y, 8).type()).isEqualTo(IRON_ORE);
  }

  @Test
  void aPlacedOreLetsThePearlLandNormally() {
    learn(3);
    vein(8, 1);
    FakeProjectile pearl = thrown();

    try (MockedStatic<XpProvenance> provenance = placed(0, Y, 8)) {
      assertThat(strike(pearl, 8).isCancelled()).isFalse();
    }
    assertThat(bench.world.blockAt(0, Y, 8).type()).isEqualTo(IRON_ORE);
  }

  @Test
  void placedOresInTheVeinAreLeft() {
    learn(3);
    vein(8, 3);
    FakeProjectile pearl = thrown();

    try (MockedStatic<XpProvenance> provenance = placed(0, Y + 1, 8)) {
      strike(pearl, 8);
    }

    assertThat(bench.world.blockAt(0, Y + 1, 8).type()).isEqualTo(IRON_ORE);
    assertThat(bench.count(IRON_ORE)).isEqualTo(2);
  }

  @Test
  void aPearlOnStoneIsLeftToBurrowingPearl() {
    learn(3);
    bench.world.set(0, Y, 8, "stone");

    assertThat(strike(thrown(), 8).isCancelled()).isFalse();
    assertThat(bench.world.blockAt(0, Y, 8).type()).isEqualTo(Id.minecraft("stone"));
  }

  @Test
  void onCooldownThePearlLandsNormally() {
    learn(1);
    vein(8, 1);
    vein(12, 1);

    assertThat(strike(thrown(), 8).isCancelled()).isTrue();
    assertThat(strike(thrown(), 12).isCancelled()).isFalse();
    assertThat(bench.world.blockAt(0, Y, 12).type()).isEqualTo(IRON_ORE);
  }

  @Test
  void anEarlierPearlIsNotATaglockOnceAnotherIsThrown() {
    learn(3);
    vein(8, 1);
    FakeProjectile first = thrown();
    thrown();

    assertThat(strike(first, 8).isCancelled()).isFalse();
  }

  private static MockedStatic<XpProvenance> placed(int x, int y, int z) {
    MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS);
    provenance.when(() -> XpProvenance.isPlayerPlaced(argThat((BlockRef block) -> block != null
        && block.x() == x && block.y() == y && block.z() == z))).thenReturn(true);
    return provenance;
  }

  private void learn(int level) {
    bench.ability("rift", "pickaxe", AbilitySlot.SECOND, level);
  }

  /** {@code size} iron ores stacked upward from {@code (0, Y, z)}. */
  private void vein(int z, int size) {
    for (int index = 0; index < size; index++) {
      bench.world.set(0, Y + index, z, "iron_ore");
    }
  }

  private FakeProjectile thrown() {
    FakeProjectile pearl = new FakeProjectile(Id.minecraft("ender_pearl"), new Loc(bench.world, 0.5D, Y + 1.5D, 1.5D));
    pearl.setShooter(bench.player);
    bench.world.add(pearl);
    bench.adapt.post(new ProjectileLaunchEvent(pearl));
    return pearl;
  }

  private ProjectileHitEvent strike(FakeProjectile pearl, int z) {
    pearl.moveTo(new Loc(bench.world, 0.5D, Y + 0.5D, z - 0.1D));
    BlockRef ore = bench.world.blockAt(0, Y, z);
    return bench.adapt.post(new ProjectileHitEvent(pearl, null, ore, BlockFace.NORTH));
  }

  @Test
  void theStrikeSendsOneCueWithTheOreItsFaceAndItsHitSound() {
    learn(1);
    vein(10, 1);
    FakeProjectile pearl = thrown();

    try (RiftCueSpy cues = new RiftCueSpy()) {
      strike(pearl, 10);

      assertThat(cues.named("ore_taglock_strike")).singleElement().satisfies((RiftCueSpy.Sent sent) -> {
        assertThat(sent.args().id("block", null)).isEqualTo(IRON_ORE);
        assertThat(sent.args().vector("normal", null)).isEqualTo(new Vec3(0D, 0D, -1D));
        assertThat(sent.args().id("hit", null)).isEqualTo(Id.minecraft("block.stone.hit"));
      });
      assertThat(cues.named("taglock_mark")).isEmpty();
    }
  }

  @Test
  void theThreadHoldsUntilTheLastBlockOfTheVeinIsPulledIn() {
    assertThat(OreTaglock.pullTicks(1)).isEqualTo(OreTaglock.PULL_TAIL_TICKS);
    assertThat(OreTaglock.pullTicks(8)).isEqualTo(7 + OreTaglock.PULL_TAIL_TICKS);
  }
}
