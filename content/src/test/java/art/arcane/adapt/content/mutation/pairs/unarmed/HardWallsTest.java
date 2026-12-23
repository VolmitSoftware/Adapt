package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedHolds;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Unarmed leading Architect, third ability: Hard Walls turns built blocks into an anvil for knockback. */
class HardWallsTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id WEAKNESS = Id.minecraft("weakness");
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private UnarmedCueSpy cues;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillArchitect.class));
    moves = new UnarmedMoves(bench);
    for (int x = -6; x <= 6; x++) {
      for (int z = -6; z <= 8; z++) {
        bench.world.set(new BlockPos(x, Y - 1, z), FakeBlockState.of("stone"));
      }
    }
    bench.player.holding(FakeItem.empty());
    bench.player.teleport(new Loc(bench.world, 0.5D, Y, 0.5D, 0F, 0F), TeleportCause.PLUGIN);
    zombie = MutationKit.zombie(bench.world, 0.5D, Y, 2.5D);
    cues = new UnarmedCueSpy();
  }

  @AfterEach
  void stop() {
    cues.close();
    moves.close();
    bench.close();
  }

  private HardWalls learn(int level) {
    bench.ability("unarmed", "architect", AbilitySlot.THIRD, level);
    return bench.handler("unarmed", "architect", AbilitySlot.THIRD, HardWalls.class);
  }

  /** Throws the zombie with Seismic Throw and flies it one tick at {@code speed} blocks a tick toward +Z. */
  private double slam(double speed) {
    moves.hurl(zombie);
    double before = zombie.damageTaken();
    moves.fly(zombie, new Vec3(0D, 0.3D, speed), false);
    return zombie.damageTaken() - before;
  }

  @Test
  void aCreatureThrownIntoAPlacedBlockTakesTheLeastImpactAndIsDazedAtTheFirstLevel() {
    learn(1);
    moves.place(0, Y, 3, "oak_planks");

    double dealt = slam(1D);

    assertThat(dealt).isCloseTo(5D, within(1.0E-9D));
    EffectInstance slow = zombie.effect(SLOWNESS);
    EffectInstance weak = zombie.effect(WEAKNESS);
    assertThat(slow).isNotNull();
    assertThat(slow.amplifier()).isEqualTo(3);
    assertThat(slow.durationTicks()).isEqualTo(30);
    assertThat(weak).isNotNull();
    assertThat(weak.amplifier()).isEqualTo(1);
    assertThat(cues.sent("hard_walls")).isTrue();
    assertThat(bench.world.blockAt(0, Y, 3).type()).isEqualTo(Id.minecraft("oak_planks"));
  }

  @Test
  void theImpactGrowsWithSpeedAndItsBoundsRiseWithLevel() {
    learn(1);
    moves.place(0, Y, 3, "oak_planks");
    assertThat(slam(6D)).isCloseTo(10D, within(1.0E-9D));

    bench.kit.learn("unarmed", "architect", AbilitySlot.THIRD, 3);
    HardWalls walls = bench.handler("unarmed", "architect", AbilitySlot.THIRD, HardWalls.class);
    walls.getConfig().spacingMillis = 0L;
    assertThat(shove(1D)).isCloseTo(9D, within(1.0E-9D));
    assertThat(shove(6.4D)).isCloseTo(16D, within(1.0E-9D));
    assertThat(shove(9D)).isCloseTo(18D, within(1.0E-9D));
  }

  /** Reports the zombie as sent flying by any shove and flies it one tick at {@code speed} toward +Z. */
  private double shove(double speed) {
    zombie.setHealth(20D);
    UnarmedHolds.shoved(bench.player, zombie);
    double before = zombie.damageTaken();
    moves.fly(zombie, new Vec3(0D, 0.3D, speed), false);
    return zombie.damageTaken() - before;
  }

  @Test
  void aSprintPunchIntoAPlacedBlockDealsTheImpact() {
    learn(1);
    moves.place(0, Y, 3, "oak_planks");
    bench.player.setSprinting(true);

    assertThat(punched(1D)).isCloseTo(5D, within(1.0E-9D));
    assertThat(cues.sent("hard_walls")).isTrue();
  }

  @Test
  void aStandingPunchDealsNoImpact() {
    learn(1);
    moves.place(0, Y, 3, "oak_planks");

    assertThat(punched(1D)).isZero();
    assertThat(cues.sent("hard_walls")).isFalse();
  }

  /** Hits the zombie with a bare fist and flies it one tick at {@code speed} blocks a tick toward +Z. */
  private double punched(double speed) {
    bench.adapt.post(new EntityDamageByEntityEvent(zombie, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 1D, false, FinalDamage.IDENTITY));
    double before = zombie.damageTaken();
    moves.fly(zombie, new Vec3(0D, 0.3D, speed), false);
    return zombie.damageTaken() - before;
  }

  @Test
  void aNaturalBlockDoesNothing() {
    learn(3);
    bench.world.set(new BlockPos(0, Y, 3), FakeBlockState.of("stone"));
    bench.world.set(new BlockPos(0, Y + 1, 3), FakeBlockState.of("stone"));

    assertThat(slam(2D)).isZero();
    assertThat(zombie.effect(SLOWNESS)).isNull();
    assertThat(cues.sent("hard_walls")).isFalse();
  }

  @Test
  void theSameCreatureTakesItOnceEveryOneAndAHalfSeconds() {
    learn(1);
    moves.place(0, Y, 3, "oak_planks");
    assertThat(slam(1D)).isPositive();

    UnarmedHolds.shoved(bench.player, zombie);
    double before = zombie.damageTaken();
    moves.fly(zombie, new Vec3(0D, 0.3D, 1D), false);

    assertThat(zombie.damageTaken() - before).isZero();
  }

  @Test
  void playersTakeHalfTheImpactAndOnlySlownessTwo() {
    learn(1);
    moves.place(0, Y, 6, "oak_planks");
    FakePlayer rival = bench.platform.player("Rival", 0.5D, Y, 5.5D);
    double before = rival.damageTaken();

    UnarmedHolds.shoved(bench.player, rival);
    rival.setOnGround(false);
    rival.setVelocity(new Vec3(0D, 0.3D, 1D));
    bench.advance(1);

    assertThat(rival.damageTaken() - before).isCloseTo(2.5D, within(1.0E-9D));
    assertThat(rival.effect(SLOWNESS).amplifier()).isEqualTo(1);
    assertThat(rival.effect(WEAKNESS)).isNull();
  }

  @Test
  void backstopGlassCountsAsAWall() {
    learn(1);
    bench.kit.learn("unarmed", "architect", AbilitySlot.SECOND, 1);
    double before = zombie.damageTaken();
    moves.clap();
    bench.advance(1);
    assertThat(bench.world.blockAt(0, Y, 3).type()).isEqualTo(Id.minecraft("tinted_glass"));

    moves.fly(zombie, new Vec3(0D, 0.3D, 1D), false);

    assertThat(zombie.damageTaken() - before).isCloseTo(5D, within(1.0E-9D));
    assertThat(bench.world.blockAt(0, Y, 3).type()).isEqualTo(Id.minecraft("tinted_glass"));
  }

  @Test
  void brickRingGlassCountsAsAWall() {
    HardWalls walls = learn(1);
    bench.kit.learn("unarmed", "architect", AbilitySlot.FIRST, 1);
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));
    bench.advance(1);

    assertThat(walls.built(bench.world.blockAt(0, Y, 4))).isTrue();
    assertThat(walls.built(bench.world.blockAt(0, Y, 2))).isFalse();
  }
}
