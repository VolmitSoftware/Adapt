package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInput;
import art.arcane.adapt.platform.event.player.PlayerInputEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeMob;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Herbalism leading Agility, second ability: Thistledown drifts a falling runner on the wind for a seed. */
class ThistledownTest {
  private static final Id SEEDS = Id.minecraft("wheat_seeds");
  private static final Id SLOW_FALLING = Id.minecraft("slow_falling");

  @TempDir
  Path data;

  private SignatureBench bench;
  private Thistledown drift;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillAgility.class));
    bench.player.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y + 10D, 0.5D));
    bench.player.setOnGround(false);
    bench.player.setVelocity(new Vec3(0.5D, -0.3D, 0D));
    bench.player.setFallDistance(4F);
    FakeItem seeds = FakeItem.of("wheat_seeds");
    seeds.setAmount(3);
    bench.player.inventory().addItem(seeds);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void holdingJumpWithoutAnEligibleMoveDoesNothing() {
    learn(1);

    jump(true);

    assertThat(drifts()).isZero();
    assertThat(bench.count(SEEDS)).isEqualTo(3);
  }

  @Test
  void holdingJumpAfterADashDriftsForASeedAndTakesTheFallAway() {
    learn(1);
    drift.launched(bench.player);

    jump(true);

    assertThat(drifts()).isEqualTo(1D);
    assertThat(bench.count(SEEDS)).isEqualTo(2);
    assertThat(held()).isTrue();
    assertThat(bench.player.fallDistance()).isZero();
  }

  @Test
  void onlyOneDriftPerAirtime() {
    learn(3);
    drift.launched(bench.player);
    jump(true);
    jump(false);

    drift.launched(bench.player);
    jump(true);

    assertThat(drifts()).isEqualTo(1D);
    land();
    bench.player.setOnGround(false);
    bench.player.setVelocity(new Vec3(0.5D, -0.3D, 0D));
    drift.launched(bench.player);
    jump(true);
    assertThat(drifts()).isEqualTo(2D);
  }

  @Test
  void theDriftKeepsTheHorizontalSpeedAndCapsTheFall() {
    learn(1);
    drift.launched(bench.player);
    jump(true);
    bench.player.setVelocity(new Vec3(0.2D, -0.6D, 0D));

    move();

    assertThat(bench.player.velocity().x()).isCloseTo(0.5D, within(1.0E-6D));
    assertThat(bench.player.velocity().y()).isCloseTo(-0.08D, within(1.0E-6D));
  }

  @Test
  void releasingJumpEndsTheDrift() {
    learn(1);
    drift.launched(bench.player);
    jump(true);

    jump(false);

    assertThat(held()).isFalse();
  }

  @Test
  void landingEndsTheDriftWithASoftStep() {
    learn(1);
    drift.launched(bench.player);
    jump(true);

    land();

    assertThat(held()).isFalse();
    assertThat(bench.player.heardSounds()).contains(Id.minecraft("block.wool.step"));
  }

  @Test
  void aHitEndsTheDrift() {
    learn(1);
    drift.launched(bench.player);
    jump(true);
    FakeMob zombie = new FakeMob(Id.minecraft("zombie"), new Loc(bench.world, 2.5D, SignatureBench.Y + 10D, 0.5D));

    bench.adapt.post(new EntityDamageByEntityEvent(bench.player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 2D, false, base -> base));

    assertThat(held()).isFalse();
  }

  @Test
  void theDriftRunsOutAfterItsTime() {
    learn(1);
    drift.launched(bench.player);
    jump(true);

    bench.advance(61);

    assertThat(held()).isFalse();
  }

  @Test
  void theDriftLengthensWithLevelAndShortensAfterAPlayerHit() {
    learn(3);
    assertThat(drift.driftTicks(bench.player, 1)).isEqualTo(60);
    assertThat(drift.driftTicks(bench.player, 3)).isEqualTo(100);
    FakePlayer rival = new FakePlayer("Rival", new Loc(bench.world, 3.5D, SignatureBench.Y + 10D, 0.5D));

    bench.adapt.post(new EntityDamageByEntityEvent(bench.player, rival, rival, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 2D, false, base -> base));

    assertThat(drift.driftTicks(bench.player, 3)).isEqualTo(30);
  }

  @Test
  void withoutASeedThereIsNoDrift() {
    learn(1);
    bench.player.inventory().removeItem(SEEDS, 3);
    drift.launched(bench.player);

    jump(true);

    assertThat(drifts()).isZero();
    assertThat(held()).isFalse();
  }

  @Test
  void aRisingPlayerDoesNotDriftUntilTheFall() {
    learn(1);
    bench.player.setVelocity(new Vec3(0.5D, 0.4D, 0D));
    drift.launched(bench.player);
    jump(true);
    assertThat(drifts()).isZero();

    bench.player.setVelocity(new Vec3(0.5D, -0.1D, 0D));
    move();

    assertThat(drifts()).isEqualTo(1D);
  }

  private void learn(int level) {
    bench.ability("herbalism", "agility", AbilitySlot.SECOND, level);
    drift = bench.handler("herbalism", "agility", AbilitySlot.SECOND, Thistledown.class);
    bench.upgrade("agility", Skyrunner.class, 1);
  }

  private void jump(boolean held) {
    bench.adapt.post(new PlayerInputEvent(bench.player, new PlayerInput(false, false, false, false, held, false, false)));
  }

  private void move() {
    Loc from = bench.player.location();
    Loc to = from.add(0.2D, -0.05D, 0D);
    bench.player.moveTo(to);
    bench.adapt.post(new PlayerMoveEvent(bench.player, from, to));
  }

  private void land() {
    bench.player.setOnGround(true);
    move();
  }

  private double drifts() {
    return bench.profile.getData().getStat(Thistledown.STAT_DRIFTS);
  }

  /** The drift's gravity hold, or Slow Falling where the attribute is missing. */
  private boolean held() {
    return !bench.player.modifiers(Attributes.GRAVITY).isEmpty() || bench.player.hasEffect(SLOW_FALLING);
  }
}
