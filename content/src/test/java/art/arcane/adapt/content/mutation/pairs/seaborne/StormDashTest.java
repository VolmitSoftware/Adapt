package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.mutation.pairs.agility.AgilityMoves;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneStormStrike;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Seaborne leading Agility, first ability: Storm Dash strikes what an Air Dash passes with Storm Strike's bolt. */
class StormDashTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillAgility.class, "agility");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void anAirDashPastThreeMobsStrikesUpToTheLevelsCap() {
    learn(1);
    List<FakeLiving> zombies = List.of(sea.zombie(0.5D), sea.zombie(0.9D), sea.zombie(1.3D));

    dash();

    assertThat(zombies.stream().filter((FakeLiving zombie) -> zombie.damageTaken() > 0D).count()).isEqualTo(2L);
    assertThat(sea.bench.world.lightningStrikes()).hasSize(2);
  }

  @Test
  void theTopLevelStrikesMoreAndHarder() {
    learn(3);
    double storm = SeaborneKit.stormDamage(sea.bench.player);
    List<FakeLiving> zombies = Stream.of(0.3D, 0.6D, 0.9D, 1.2D).map(sea::zombie).toList();

    dash();

    assertThat(zombies).allSatisfy((FakeLiving zombie) -> assertThat(zombie.damageTaken()).isCloseTo(storm * 1.25D, within(1.0E-6D)));
  }

  @Test
  void theFirstLevelBoltDealsThreeQuartersOfStormStrike() {
    learn(1);
    double storm = SeaborneKit.stormDamage(sea.bench.player);
    FakeLiving zombie = sea.zombie(0.8D);

    dash();

    assertThat(storm).isPositive();
    assertThat(zombie.damageTaken()).isCloseTo(storm * 0.75D, within(1.0E-6D));
  }

  @Test
  void itWorksWithNoRainAndNoWater() {
    learn(1);
    FakeLiving zombie = sea.zombie(0.8D);

    assertThat(SeaborneWet.isWet(sea.bench.player)).isFalse();
    dash();

    assertThat(zombie.damageTaken()).isPositive();
  }

  @Test
  void aDashOverACreaturesHeadStrikesIt() {
    learn(1);
    FakeLiving below = MutationKit.zombie(sea.bench.world, 1.0D, SignatureBench.Y - 2.6D, 0.5D);
    FakeLiving farBelow = MutationKit.zombie(sea.bench.world, 1.0D, SignatureBench.Y - 6D, 0.5D);

    dash();

    assertThat(below.damageTaken()).isPositive();
    assertThat(farBelow.damageTaken()).isZero();
  }

  @Test
  void theSameCreatureIsNotStruckTwiceWithinTheGap() {
    learn(1);
    FakeLiving zombie = sea.zombie(0.8D);
    dash();
    double once = zombie.damageTaken();
    land();

    dash();

    assertThat(once).isPositive();
    assertThat(zombie.damageTaken()).isEqualTo(once);
  }

  @Test
  void theFirstCreatureStruckIsKnockedAside() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(sea.bench.world, 1.0D, SignatureBench.Y, 1.2D);

    dash();

    assertThat(zombie.damageTaken()).isPositive();
    assertThat(zombie.velocity().withY(0D).length()).isGreaterThan(0.5D);
  }

  @Test
  void farmedMobsAndOwnPetsAreNeverStruck() {
    learn(3);
    FakeLiving farmed = sea.zombie(0.6D);
    MobOrigin.record(farmed, CreatureSpawnEvent.Reason.SPAWNER);
    SeaMob wolf = sea.bench.world.add(new SeaMob(Id.minecraft("wolf"), new Loc(sea.bench.world, 1.4D, SignatureBench.Y, 0.5D)));
    wolf.setTameOwner(sea.bench.player.uuid());

    dash();

    assertThat(farmed.damageTaken()).isZero();
    assertThat(wolf.damageTaken()).isZero();
    assertThat(sea.bench.world.lightningStrikes()).isEmpty();
  }

  @Test
  void playersAreStruckOnlyWhereStormStrikeStrikesPlayers() throws ReflectiveOperationException {
    learn(1);
    FakePlayer other = sea.bench.platform.player("Other", 1.3D, SignatureBench.Y, 0.5D);

    dash();
    assertThat(other.damageTaken()).isZero();

    land();
    strikePlayers(true);
    dash();
    double once = other.damageTaken();
    land();
    dash();

    assertThat(once).isPositive();
    assertThat(other.damageTaken()).isEqualTo(once);
  }

  @Test
  void aSlideStrikesWhatItPasses() {
    sea.ability(AbilitySlot.FIRST, 1, StormDash.class);
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    sea.bench.upgrade("agility", Slipstream.class, 1);
    FakeLiving zombie = sea.zombie(0.8D);
    sea.bench.player.setSprinting(true);
    sea.bench.player.setOnGround(true);
    Loc from = sea.bench.player.location();
    Loc to = from.add(0D, 0D, 0.2D);
    sea.bench.player.moveTo(to);
    sea.bench.adapt.post(new PlayerMoveEvent(sea.bench.player, from, to));

    sea.bench.adapt.post(new PlayerToggleSneakEvent(sea.bench.player, true));
    sea.bench.advance(14);

    assertThat(AgilityMoves.movedWithin(sea.bench.player, 10_000L, AgilityMoves.MoveKind.SLIDE)).isTrue();
    assertThat(zombie.damageTaken()).isPositive();
  }

  @Test
  void noDashNoStrike() {
    learn(3);
    FakeLiving zombie = sea.zombie(0.8D);

    sea.bench.advance(10);

    assertThat(zombie.damageTaken()).isZero();
  }

  private void learn(int level) {
    sea.ability(AbilitySlot.FIRST, level, StormDash.class);
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    sea.bench.upgrade("agility", Skyrunner.class, 1);
  }

  private static void strikePlayers(boolean strike) throws ReflectiveOperationException {
    SeaborneStormStrike storm = SeaborneKit.storm();
    Object config = storm.getConfig();
    Field field = config.getClass().getDeclaredField("strikePlayers");
    field.setAccessible(true);
    field.setBoolean(config, strike);
  }

  /** A Skyrunner air dash from a fresh airtime, and the ticks the path is watched. */
  private void dash() {
    sea.bench.player.setOnGround(true);
    move();
    sea.bench.player.setOnGround(false);
    move();
    sea.bench.adapt.post(new PlayerInteractEvent(sea.bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        FakeItem.empty(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    sea.bench.player.setVelocity(Vec3.ZERO);
    sea.bench.advance(10);
  }

  private void land() {
    sea.bench.player.setVelocity(Vec3.ZERO);
    sea.bench.player.setOnGround(true);
    move();
  }

  private void move() {
    Loc at = sea.bench.player.location();
    sea.bench.adapt.post(new PlayerMoveEvent(sea.bench.player, at, at));
  }
}
