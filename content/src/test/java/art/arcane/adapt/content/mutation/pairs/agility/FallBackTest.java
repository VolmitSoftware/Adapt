package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillGolemancy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Golemancy, second ability: Fall Back carries a recovery jump to your Guardian. */
class FallBackTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillGolemancy.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aRecoveryJumpCarriesYouToYourGuardianWhichTakesTheAttacker() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 3.5D);
    try (AgilityGolems golems = new AgilityGolems(bench)) {
      AgilityMob guardian = golems.golem(8.5D, 0.5D, GolemCoreType.GUARDIAN);
      AgilityParents.struck(bench, zombie);

      AgilityParents.jump(bench);

      assertThat(bench.player.velocity().x()).isGreaterThan(0.5D);
      assertThat(guardian.target()).isEqualTo(zombie);
    }
  }

  @Test
  void aGuardianTooFarAwayLeavesTheJumpAlone() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 3.5D);
    try (AgilityGolems golems = new AgilityGolems(bench)) {
      AgilityMob guardian = golems.golem(30.5D, 0.5D, GolemCoreType.GUARDIAN);
      AgilityParents.struck(bench, zombie);

      AgilityParents.jump(bench);

      assertThat(guardian.target()).isNull();
    }
  }

  private void learn(int level) {
    bench.ability("agility", "golemancy", AbilitySlot.SECOND, level);
    AgilityParents.learn(bench, "agility", Untouchable.class, 1);
  }
}
