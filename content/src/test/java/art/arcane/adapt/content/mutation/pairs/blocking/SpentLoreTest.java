package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Discovery, third ability: Spent Lore spends levels on a ring that stops shots from outside. */
class SpentLoreTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "discovery", SkillDiscovery.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void swapWithTheShieldRaisedSpendsThreeLevelsAndStopsAnArrowFromOutside() {
    learn(1);
    shield.bench.player.setLevel(5);

    PlayerSwapHandItemsEvent swap = swap();
    FakeProjectile arrow = shot("arrow", archer(0.5D, 10.5D), 0.5D, 5.5D, new Vec3(0D, 0D, -1.5D));
    shield.bench.advance(1);

    assertThat(swap.isCancelled()).isTrue();
    assertThat(shield.bench.player.level()).isEqualTo(2);
    assertThat(arrow.pickupRule()).isEqualTo(ArrowPickup.DISALLOWED);
    assertThat(arrow.velocity().z()).isZero();
    assertThat(arrow.velocity().y()).isNegative();
  }

  @Test
  void underTheCostNothingHappensAndNoCooldownStarts() {
    SpentLore lore = learn(1);
    shield.bench.player.setLevel(2);

    swap();
    FakeProjectile arrow = shot("arrow", archer(0.5D, 10.5D), 0.5D, 5.5D, new Vec3(0D, 0D, -1.5D));
    shield.bench.advance(1);

    assertThat(shield.bench.player.level()).isEqualTo(2);
    assertThat(shield.bench.ready(lore)).isTrue();
    assertThat(arrow.velocity().z()).isEqualTo(-1.5D);
  }

  @Test
  void anArrowShotFromInsideLeavesFreely() {
    learn(1);
    shield.bench.player.setLevel(5);

    swap();
    FakeProjectile arrow = shot("arrow", archer(1.5D, 1.5D), 1.5D, 2.5D, new Vec3(0D, 0D, 1.5D));
    shield.bench.advance(1);

    assertThat(arrow.velocity().z()).isEqualTo(1.5D);
    assertThat(arrow.pickupRule()).isNotEqualTo(ArrowPickup.DISALLOWED);
  }

  @Test
  void aGhastFireballIsRemovedAtTheEdge() {
    learn(1);
    shield.bench.player.setLevel(5);

    swap();
    FakeProjectile fireball = shot("fireball", archer(0.5D, 20.5D), 0.5D, 5.5D, new Vec3(0D, 0D, -1.5D));
    shield.bench.advance(1);

    assertThat(fireball.isValid()).isFalse();
  }

  @Test
  void theRingStaysWhereItRoseAndEndsOnTime() {
    learn(1);
    shield.bench.player.setLevel(5);
    swap();
    shield.bench.player.teleport(new Loc(shield.bench.world, 40.5D, Y, 40.5D), TeleportCause.PLUGIN);

    FakeProjectile early = shot("arrow", archer(0.5D, 10.5D), 0.5D, 5.5D, new Vec3(0D, 0D, -1.5D));
    shield.bench.advance(1);
    assertThat(early.velocity().z()).isZero();

    shield.bench.advance(125);
    FakeProjectile late = shot("arrow", archer(0.5D, 10.5D), 0.5D, 5.5D, new Vec3(0D, 0D, -1.5D));
    shield.bench.advance(1);

    assertThat(late.velocity().z()).isEqualTo(-1.5D);
  }

  @Test
  void theTopLevelCostsTwoLevelsAndReachesSixBlocks() {
    learn(3);
    shield.bench.player.setLevel(2);

    swap();
    FakeProjectile arrow = shot("arrow", archer(0.5D, 12.5D), 0.5D, 7.5D, new Vec3(0D, 0D, -1.5D));
    shield.bench.advance(1);

    assertThat(shield.bench.player.level()).isZero();
    assertThat(arrow.velocity().z()).isZero();
  }

  @Test
  void aSecondPressDuringTheCooldownSpendsNothing() {
    SpentLore lore = learn(1);
    shield.bench.player.setLevel(10);
    swap();
    shield.bench.advance(2);

    swap();

    assertThat(shield.bench.player.level()).isEqualTo(7);
    assertThat(shield.bench.ready(lore)).isFalse();
  }

  @Test
  void swapWithoutTheShieldRaisedSwapsNormally() {
    learn(1);
    shield.bench.player.setLevel(5);
    shield.shield();
    shield.bench.player.setBlocking(false);

    PlayerSwapHandItemsEvent swap = post();

    assertThat(swap.isCancelled()).isFalse();
    assertThat(shield.bench.player.level()).isEqualTo(5);
  }

  private SpentLore learn(int level) {
    return shield.ability(AbilitySlot.THIRD, level, SpentLore.class);
  }

  private FakeLiving archer(double x, double z) {
    return shield.bench.world.add(new FakeLiving(Id.minecraft("skeleton"), new Loc(shield.bench.world, x, Y, z)));
  }

  private FakeProjectile shot(String type, FakeLiving shooter, double x, double z, Vec3 velocity) {
    FakeProjectile shot = shield.bench.world.add(new FakeProjectile(Id.minecraft(type),
        new Loc(shield.bench.world, x, Y + 1D, z)));
    shot.setShooter(shooter);
    shot.setVelocity(velocity);
    return shot;
  }

  private PlayerSwapHandItemsEvent swap() {
    shield.shield();
    shield.bench.player.setBlocking(true);
    return post();
  }

  private PlayerSwapHandItemsEvent post() {
    return shield.bench.adapt.post(new PlayerSwapHandItemsEvent(shield.bench.player,
        shield.bench.player.inventory().offHand(), shield.bench.player.inventory().mainHand()));
  }
}
