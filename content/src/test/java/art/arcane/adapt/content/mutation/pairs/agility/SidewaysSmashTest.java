package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Agility leading Kinetics, first ability: Sideways Smash turns a mace dash into a creature into a smash. */
class SidewaysSmashTest {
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
  void aMaceDashIntoAZombieSmashesItAndThrowsTheCrowd() {
    learn(1);
    bench.player.holding(FakeItem.of("mace"));
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    AgilityMob bystander = AgilityMob.at(bench, "zombie", 2.5D, 1.5D);

    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);

    assertThat(zombie.damageTaken()).isGreaterThanOrEqualTo(SidewaysSmash.smashBonus(4D));
    assertThat(bystander.velocity().x()).isGreaterThan(0D);
  }

  @Test
  void theTopLevelCountsAHigherFall() {
    assertThat(SidewaysSmash.smashBonus(8D)).isGreaterThan(SidewaysSmash.smashBonus(4D));
    learn(3);
    bench.player.holding(FakeItem.of("mace"));
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);

    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);

    assertThat(zombie.damageTaken()).isGreaterThanOrEqualTo(SidewaysSmash.smashBonus(8D));
  }

  @Test
  void aDashWithoutAMaceDoesNotSmash() {
    learn(3);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);

    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);

    assertThat(zombie.damageTaken()).isZero();
  }

  private void learn(int level) {
    bench.ability("agility", "kinetics", AbilitySlot.FIRST, level);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
  }
}
