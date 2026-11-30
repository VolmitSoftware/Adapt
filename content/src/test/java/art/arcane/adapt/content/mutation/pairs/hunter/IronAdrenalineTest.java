package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillGolemancy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Golemancy, third ability: Iron Adrenaline lets a hurt golem drive your hits. */
class IronAdrenalineTest {
  @TempDir
  Path data;

  private HunterBench hunter;
  private HunterGolems golems;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "golemancy", SkillGolemancy.class);
    golems = new HunterGolems(hunter);
  }

  @AfterEach
  void stop() {
    golems.close();
    hunter.close();
  }

  @Test
  void aBatteredGolemBesideYouRaisesYourHits() {
    hunter.learn(AbilitySlot.THIRD, 1);
    hunter.bench.upgrade("hunter", BloodFrenzy.class, 1);
    golems.golem(3.5D, 0.5D, GolemCoreType.GUARDIAN).setHealth(10D);

    assertThat(hunter.hit(hunter.zombie(0.5D, 2.5D), 10D).damage()).isGreaterThan(10D);
  }

  @Test
  void theTopLevelCountsTheGolemsHealthInFull() {
    hunter.learn(AbilitySlot.THIRD, 1);
    hunter.bench.upgrade("hunter", BloodFrenzy.class, 1);
    golems.golem(3.5D, 0.5D, GolemCoreType.GUARDIAN).setHealth(10D);
    double first = hunter.hit(hunter.zombie(0.5D, 2.5D), 10D).damage();
    hunter.relearn(AbilitySlot.THIRD, 3);

    assertThat(hunter.hit(hunter.zombie(0.5D, 3.5D), 10D).damage()).isGreaterThan(first);
  }

  @Test
  void aHealthyGolemChangesNothing() {
    hunter.learn(AbilitySlot.THIRD, 3);
    hunter.bench.upgrade("hunter", BloodFrenzy.class, 1);
    golems.golem(3.5D, 0.5D, GolemCoreType.GUARDIAN);

    assertThat(hunter.hit(hunter.zombie(0.5D, 2.5D), 10D).damage()).isEqualTo(10D);
  }
}
