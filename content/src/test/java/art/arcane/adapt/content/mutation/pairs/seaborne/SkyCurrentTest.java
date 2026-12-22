package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneHydroJet;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import art.arcane.adapt.content.mutation.pairs.agility.AgilityMoves;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Seaborne leading Agility, third ability: Sky Current's air jets and the water breach. */
class SkyCurrentTest {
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
  void aMidAirSneakAfterASprintJumpJetsAlongTheLookOnAMaelstromCharge() {
    Maelstrom maelstrom = learn(1, 3);
    int before = maelstrom.charges(sea.bench.player);
    leap();
    sea.bench.player.setFallDistance(5F);

    sea.bench.player.setSneaking(true);
    sea.bench.adapt.post(new PlayerToggleSneakEvent(sea.bench.player, true));

    assertThat(sea.bench.player.velocity().length()).isGreaterThan(0.8D);

    assertThat(jets()).isEqualTo(1);
    assertThat(maelstrom.charges(sea.bench.player)).isEqualTo(before - 1);
    assertThat(sea.bench.player.fallDistance()).isZero();
  }

  @Test
  void airJetsStopAtTheLevelsCountAndTheTopLevelGivesMore() {
    learn(1, 3);
    leap();
    for (int press = 0; press < 4; press++) {
      sneak();
    }
    assertThat(jets()).isEqualTo(2);

    sea.close();
    sea = new SeaBench(data, SkillAgility.class, "agility");
    Maelstrom maelstrom = learn(3, 3);
    leap();
    int pool = maelstrom.charges(sea.bench.player);
    for (int press = 0; press < 6; press++) {
      sneak();
    }
    assertThat(jets()).isEqualTo(Math.min(4, pool));
    assertThat(pool).isGreaterThanOrEqualTo(3);
  }

  @Test
  void noAgilityMoveMeansNoJet() {
    Maelstrom maelstrom = learn(3, 3);
    int before = maelstrom.charges(sea.bench.player);
    airborne();

    sneak();

    assertThat(jets()).isZero();
    assertThat(maelstrom.charges(sea.bench.player)).isEqualTo(before);
  }

  @Test
  void aMidAirSneakBesideAWallLatchesAndDoesNotJet() {
    Maelstrom maelstrom = learn(3, 3);
    sea.bench.upgrade("agility", Skyrunner.class, 1);
    wall(1, 0);
    int before = maelstrom.charges(sea.bench.player);
    leap();

    sneak();

    assertThat(jets()).isZero();
    assertThat(maelstrom.charges(sea.bench.player)).isEqualTo(before);
  }

  @Test
  void withSkyrunnerAMidAirSneakSpendsSkyrunnerChargesFirst() {
    Maelstrom maelstrom = learn(3, 3);
    Skyrunner sky = sea.bench.upgrade("agility", Skyrunner.class, 1);
    int before = maelstrom.charges(sea.bench.player);
    leap();
    int skyCharges = sky.charges.getOrDefault(sea.bench.player.uuid(), 0);
    assertThat(skyCharges).isPositive();

    for (int press = 0; press < skyCharges; press++) {
      sneak();
    }
    assertThat(jets()).isZero();
    assertThat(maelstrom.charges(sea.bench.player)).isEqualTo(before);
    assertThat(sky.charges.getOrDefault(sea.bench.player.uuid(), 0)).isZero();

    sneak();

    assertThat(jets()).isEqualTo(1);
    assertThat(maelstrom.charges(sea.bench.player)).isEqualTo(before - 1);
  }

  @Test
  void airJetsRefillOnLandingAndWaterEntryButNotOnAWallGrab() {
    learn(1, 3);
    leap();
    sneak();
    sneak();
    assertThat(jets()).isEqualTo(2);

    sea.bench.upgrade("agility", Skyrunner.class, 1);
    wall(1, 0);
    sneak();
    sea.bench.world.set(new BlockPos(1, SignatureBench.Y, 0), FakeBlockState.of("air"));
    assertThat(jets()).isEqualTo(2);

    sea.bench.player.setOnGround(true);
    move();
    assertThat(jets()).isZero();

    leap();
    sneak();
    sea.bench.player.setInWater(true);
    move();
    sea.bench.player.setInWater(false);
    assertThat(jets()).isZero();
  }

  @Test
  void aTwoWallChimneyGivesNoAirJetsAndTheClimbEnds() {
    Maelstrom maelstrom = learn(3, 3);
    sea.bench.upgrade("agility", Skyrunner.class, 1);
    wall(1, 0);
    wall(-1, 0);
    int before = maelstrom.charges(sea.bench.player);
    leap();

    for (int press = 0; press < 12; press++) {
      sneak();
    }

    assertThat(jets()).isZero();
    assertThat(maelstrom.charges(sea.bench.player)).isEqualTo(before);
  }

  @Test
  void withoutMaelstromTheSourcesWaitAndNoJetIsSpent() {
    sea.ability(AbilitySlot.THIRD, 3, SkyCurrent.class);
    assertThat(SeaborneKit.level(sea.bench.player, SeaborneHydroJet.ID)).isZero();
    leap();

    sneak();

    assertThat(jets()).isZero();
  }

  @Test
  void aWaterBreachAddsLiftAndOneExtraAirJetWithNoRefund() {
    Maelstrom maelstrom = learn(1, 3);
    sea.jet();
    int afterJet = maelstrom.charges(sea.bench.player);
    sea.bench.player.setInWater(false);
    sea.bench.player.setSwimming(false);
    sea.bench.player.setOnGround(false);
    sea.bench.player.setVelocity(new Vec3(1D, 0.3D, 0D));

    sea.bench.advance(3);

    assertThat(sea.bench.player.velocity().y()).isCloseTo(SkyCurrent.launchSpeed(4D), within(1.0E-6D));
    assertThat(maelstrom.charges(sea.bench.player)).isEqualTo(afterJet);
    for (int press = 0; press < 5; press++) {
      sneak();
    }
    assertThat(jets()).isEqualTo(Math.min(3, afterJet));
  }

  @Test
  void theBreachLiftClimbsTheConfiguredHeight() {
    assertThat(SkyCurrent.launchSpeed(4D)).isBetween(0.8D, 1.0D);
    assertThat(SkyCurrent.launchSpeed(8D)).isGreaterThan(SkyCurrent.launchSpeed(6D));
  }

  private Maelstrom learn(int level, int maelstromLevel) {
    sea.ability(AbilitySlot.THIRD, level, SkyCurrent.class);
    return sea.bench.upgrade("seaborne", Maelstrom.class, maelstromLevel);
  }

  private int jets() {
    return AgilityMoves.Airtime.count(sea.bench.player, SkyCurrent.JETS);
  }

  private void wall(int x, int z) {
    sea.bench.world.set(new BlockPos(x, SignatureBench.Y, z), FakeBlockState.of("stone"));
  }

  /** A sprint-jump: the window opens and the player leaves the ground. */
  private void leap() {
    sea.bench.player.setOnGround(true);
    move();
    sea.bench.player.setSprinting(true);
    sea.bench.adapt.post(new PlayerJumpEvent(sea.bench.player, sea.bench.player.location()));
    airborne();
  }

  private void airborne() {
    sea.bench.player.setOnGround(false);
    move();
  }

  private void sneak() {
    sea.bench.player.setSneaking(true);
    sea.bench.adapt.post(new PlayerToggleSneakEvent(sea.bench.player, true));
    sea.bench.player.setSneaking(false);
    sea.bench.adapt.post(new PlayerToggleSneakEvent(sea.bench.player, false));
    sea.bench.player.setVelocity(Vec3.ZERO);
  }

  private void move() {
    Loc at = sea.bench.player.location();
    sea.bench.adapt.post(new PlayerMoveEvent(sea.bench.player, at, at));
  }
}
