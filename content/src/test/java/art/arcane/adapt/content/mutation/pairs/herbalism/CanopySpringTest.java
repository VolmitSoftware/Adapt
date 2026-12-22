package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.AgilityHighJump;
import art.arcane.adapt.content.adaptation.agility.AgilitySuperJump;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Herbalism leading Agility, third ability: Canopy Spring makes plants walls and landing pads. */
class CanopySpringTest {
  private static final int AIR = SignatureBench.Y + 10;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Skyrunner skyrunner;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillAgility.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void touchingNaturalLeavesLatchesAndRefreshesOneCharge() {
    learn(1);
    leaves(0, AIR, 1, false);
    airborneAt(AIR);

    move();

    assertThat(refreshes()).isEqualTo(1D);
    assertThat(skyrunner.charges.get(bench.player.uuid())).isGreaterThanOrEqualTo(1);
    assertThat(bench.player.heardSounds()).contains(Id.minecraft("block.azalea_leaves.step"));
  }

  @Test
  void theTopLevelRefreshesTwoPerTouch() {
    learn(3);
    leaves(0, AIR, 1, false);
    airborneAt(AIR);

    move();

    assertThat(refreshes()).isEqualTo(2D);
  }

  @Test
  void plantRefreshesStopAtTheAirtimeCap() {
    learn(1);
    for (int touch = 0; touch < 5; touch++) {
      leaves(0, AIR, 1, false);
      airborneAt(AIR);
      move();
      bench.world.set(new BlockPos(0, AIR, 1), FakeBlockState.of("air"));
      move();
    }

    assertThat(refreshes()).isEqualTo(3D);
  }

  @Test
  void placedLeavesNeitherLatchNorRefresh() {
    learn(3);
    leaves(0, AIR, 1, true);
    airborneAt(AIR);

    move();

    assertThat(refreshes()).isZero();
    assertThat(CanopySpring.latchSurface(bench.world.blockAt(0, AIR, 1))).isFalse();
    leaves(0, AIR, 1, false);
    assertThat(CanopySpring.latchSurface(bench.world.blockAt(0, AIR, 1))).isTrue();
    assertThat(CanopySpring.latchSurface(bench.world.blockAt(0, AIR, 2))).isFalse();
  }

  @Test
  void hayRefreshesOncePerAirtime() {
    learn(3);
    bench.world.set(new BlockPos(0, AIR, 1), FakeBlockState.of("hay_block"));
    airborneAt(AIR);
    move();
    bench.world.set(new BlockPos(0, AIR, 1), FakeBlockState.of("air"));
    move();
    skyrunner.setCharges(bench.player, 0, skyrunner.getMidAirCharges(3));
    bench.world.set(new BlockPos(0, AIR, 1), FakeBlockState.of("hay_block"));

    move();

    assertThat(refreshes()).isEqualTo(1D);
  }

  @Test
  void aRipeCropCatchesTheFallAndIsNotTrampled() {
    learn(1);
    int y = SignatureBench.Y;
    bench.world.set(new BlockPos(0, y - 1, 0), FakeBlockState.of("farmland"));
    bench.world.set(new BlockPos(0, y, 0), new FakeBlockState(Id.minecraft("wheat"), Map.of("age", "7")));
    bench.player.moveTo(new Loc(bench.world, 0.5D, y, 0.5D));

    EntityDamageEvent fall = fall();
    PlayerInteractEvent trample = trample(y - 1);

    assertThat(fall.isCancelled()).isTrue();
    assertThat(trample.isCancelled()).isTrue();
    assertThat(canopy().landing(bench.player)).isNotNull();
  }

  @Test
  void anUnripeCropCatchesNothing() {
    learn(3);
    int y = SignatureBench.Y;
    bench.world.set(new BlockPos(0, y - 1, 0), FakeBlockState.of("farmland"));
    bench.world.set(new BlockPos(0, y, 0), new FakeBlockState(Id.minecraft("wheat"), Map.of("age", "3")));
    airborneAt(y + 1);
    move();
    bench.player.moveTo(new Loc(bench.world, 0.5D, y, 0.5D));
    bench.player.setOnGround(true);

    move();

    assertThat(canopy().landing(bench.player)).isNull();
    assertThat(bench.profile.getData().getStat(CanopySpring.STAT_CATCHES)).isZero();
  }

  @Test
  void landingOnLeavesSpringsOneBoostedJump() {
    learn(1);
    landOnLeaves();

    bench.adapt.post(new PlayerJumpEvent(bench.player, bench.player.location()));
    bench.adapt.post(new PlayerJumpEvent(bench.player, bench.player.location()));

    assertThat(bench.player.verticalMotions()).hasSize(1);
    assertThat(bench.player.verticalMotions().get(0)).isCloseTo(AgilityHighJump.launchVelocity(3D), within(1.0E-6D));
    assertThat(bench.profile.getData().getStat(CanopySpring.STAT_CATCHES)).isEqualTo(1D);
    assertThat(bench.profile.getData().getStat(CanopySpring.STAT_SPRINGS)).isEqualTo(1D);
  }

  @Test
  void theSpringRisesWithLevelAndScalesASuperJump() {
    learn(3);
    landOnLeaves();

    assertThat(AgilitySuperJump.scaledHeight(bench.player, 2D)).isCloseTo(5D, within(1.0E-6D));
    bench.adapt.post(new PlayerJumpEvent(bench.player, bench.player.location()));

    assertThat(bench.player.verticalMotions().get(0)).isCloseTo(AgilityHighJump.launchVelocity(5D), within(1.0E-6D));
    assertThat(AgilitySuperJump.scaledHeight(bench.player, 2D)).isCloseTo(2D, within(1.0E-6D));
  }

  @Test
  void theSpringLapsesAfterItsWindow() {
    learn(1);
    landOnLeaves();

    bench.advance(13);
    bench.adapt.post(new PlayerJumpEvent(bench.player, bench.player.location()));

    assertThat(bench.player.verticalMotions()).isEmpty();
  }

  @Test
  void bareGroundCatchesNothing() {
    learn(3);
    bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 0), FakeBlockState.of("stone"));
    bench.player.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D));

    assertThat(canopy().landing(bench.player)).isNull();
  }

  private CanopySpring canopy() {
    return bench.handler("herbalism", "agility", AbilitySlot.THIRD, CanopySpring.class);
  }

  private void learn(int level) {
    bench.ability("herbalism", "agility", AbilitySlot.THIRD, level);
    assertThat(bench.handler("herbalism", "agility", AbilitySlot.THIRD, CanopySpring.class)).isNotNull();
    skyrunner = bench.upgrade("agility", Skyrunner.class, 3);
  }

  private void leaves(int x, int y, int z, boolean persistent) {
    bench.world.set(new BlockPos(x, y, z), new FakeBlockState(Id.minecraft("oak_leaves"),
        Map.of("persistent", String.valueOf(persistent))));
  }

  /** In the air at {@code y}, facing south, with every mid-air charge spent. */
  private void airborneAt(int y) {
    bench.player.moveTo(new Loc(bench.world, 0.5D, y, 0.5D));
    bench.player.setOnGround(false);
    skyrunner.setCharges(bench.player, 0, skyrunner.getMidAirCharges(3));
  }

  private void landOnLeaves() {
    int y = SignatureBench.Y;
    leaves(0, y - 1, 0, true);
    airborneAt(y);
    move();
    bench.player.setOnGround(true);
    move();
  }

  private void move() {
    Loc at = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, at, at));
  }

  private EntityDamageEvent fall() {
    return bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.FALL, Id.minecraft("fall"), 6D, base -> base));
  }

  private PlayerInteractEvent trample(int y) {
    return bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.PHYSICAL, Hand.MAIN_HAND, FakeItem.empty(),
        bench.world.blockAt(0, y, 0), BlockFace.UP, null, null, null));
  }

  private double refreshes() {
    return bench.profile.getData().getStat(CanopySpring.STAT_REFRESHES);
  }
}
