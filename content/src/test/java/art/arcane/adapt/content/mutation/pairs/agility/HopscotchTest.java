package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Agility leading Kinetics, second ability: Hopscotch bounces an air dash off the creature it runs into. */
class HopscotchTest {
  private static final Id BOUNCES = Id.adapt("agility/hopscotch/bounces");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillKinetics.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aDashIntoAZombieBlastsItAndBouncesYouUpWithTheChargeBack() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    AgilityParents.sprintJump(bench);
    int charges = AgilityMoves.airCharges(bench.player);

    AgilityParents.leftClickAir(bench);

    assertThat(zombie.damageTaken()).isEqualTo(4D);
    assertThat(Math.hypot(zombie.velocity().x(), zombie.velocity().z())).isGreaterThan(0.4D);
    assertThat(bench.player.velocity().y()).isGreaterThan(0D);
    assertThat(AgilityMoves.airCharges(bench.player)).isEqualTo(charges);
    assertThat(bench.player.fallDistance()).isZero();
  }

  @Test
  void theTopLevelHitsHarderAndThrowsFarther() {
    learn(3);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    AgilityParents.sprintJump(bench);

    AgilityParents.leftClickAir(bench);

    assertThat(zombie.damageTaken()).isEqualTo(8D);
    assertThat(Math.hypot(zombie.velocity().x(), zombie.velocity().z())).isGreaterThan(0.9D);
  }

  @Test
  void aCreatureBouncesYouOnlyOncePerAirtime() {
    learn(3);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    AgilityParents.sprintJump(bench);

    AgilityParents.leftClickAir(bench);
    AgilityParents.leftClickAir(bench);

    assertThat(zombie.damageTaken()).isEqualTo(8D);
    assertThat(AgilityMoves.Airtime.count(bench.player, BOUNCES)).isEqualTo(1);
  }

  @Test
  void bouncesStopAtTheLevelCapAndLandingResetsThem() {
    learn(1);
    List<AgilityMob> pack = List.of(AgilityMob.at(bench, "zombie", 0.5D, 1.5D), AgilityMob.at(bench, "zombie", 0.6D, 1.5D),
        AgilityMob.at(bench, "zombie", 0.4D, 1.5D), AgilityMob.at(bench, "zombie", 0.5D, 1.6D));
    AgilityParents.sprintJump(bench);

    for (int dash = 0; dash < 5; dash++) {
      AgilityParents.leftClickAir(bench);
    }

    assertThat(pack.stream().filter((AgilityMob mob) -> mob.damageTaken() > 0D).count()).isEqualTo(3L);
    bench.player.setOnGround(true);
    AgilityParents.move(bench);
    assertThat(AgilityMoves.Airtime.count(bench.player, BOUNCES)).isZero();
  }

  @Test
  void anotherPlayerTakesHalfDamageAndLessKnockback() {
    learn(1);
    FakePlayer rival = bench.world.add(new FakePlayer("Rival", new Loc(bench.world, 0.5D, SignatureBench.Y, 1.5D)));
    bench.platform.host().track(rival);
    double before = rival.health();
    AgilityParents.sprintJump(bench);

    AgilityParents.leftClickAir(bench);

    assertThat(before - rival.health()).isEqualTo(2D);
    assertThat(Math.hypot(rival.velocity().x(), rival.velocity().z())).isLessThan(0.3D);
  }

  @Test
  void aVillagerIsLeftAlone() {
    learn(3);
    AgilityMob villager = AgilityMob.at(bench, "villager", 0.5D, 1.5D);
    AgilityParents.sprintJump(bench);

    AgilityParents.leftClickAir(bench);

    assertThat(villager.damageTaken()).isZero();
    assertThat(AgilityMoves.Airtime.count(bench.player, BOUNCES)).isZero();
  }

  private void learn(int level) {
    bench.ability("agility", "kinetics", AbilitySlot.SECOND, level);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
  }
}
