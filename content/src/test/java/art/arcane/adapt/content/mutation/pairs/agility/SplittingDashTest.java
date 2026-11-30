package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillAxes;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Axes, first ability: Splitting Dash cleaves creatures an axe dash passes. */
class SplittingDashTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillAxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anAxeDashCleavesTwoCreaturesAtTheFirstLevel() {
    learn(1);
    bench.player.holding(FakeItem.of("iron_axe"));
    List<AgilityMob> crowd = List.of(AgilityMob.at(bench, "zombie", 0.5D, 1.5D), AgilityMob.at(bench, "zombie", 1.5D, 0.5D),
        AgilityMob.at(bench, "zombie", -0.5D, 0.5D));

    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);

    assertThat(crowd.stream().filter((AgilityMob mob) -> mob.damageTaken() > 0D).count()).isEqualTo(2L);
  }

  @Test
  void aDashWithoutAnAxeCleavesNothing() {
    learn(3);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);

    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);

    assertThat(zombie.damageTaken()).isZero();
  }

  private void learn(int level) {
    bench.ability("agility", "axes", AbilitySlot.FIRST, level);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
  }
}
