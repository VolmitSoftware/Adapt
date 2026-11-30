package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Agility leading Kinetics, third ability: Dive Roll braces you after rolling out of a mace dive. */
class DiveRollTest {
  private static final Id RESISTANCE = Id.minecraft("resistance");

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
  void rollingOutOfAMaceDiveBracesYou() {
    learn(1);
    bench.player.holding(FakeItem.of("mace"));

    assertThat(AgilityParents.fall(bench, 8F).isCancelled()).isTrue();

    assertThat(bench.player.effect(RESISTANCE).durationTicks()).isEqualTo(40);
  }

  @Test
  void theTopLevelBracesLonger() {
    learn(3);
    bench.player.holding(FakeItem.of("mace"));

    AgilityParents.fall(bench, 8F);

    assertThat(bench.player.effect(RESISTANCE).durationTicks()).isEqualTo(80);
  }

  @Test
  void aRollWithoutAMaceIsNotADive() {
    learn(3);

    AgilityParents.fall(bench, 8F);

    assertThat(bench.player.hasEffect(RESISTANCE)).isFalse();
  }

  private void learn(int level) {
    bench.ability("agility", "kinetics", AbilitySlot.THIRD, level);
    AgilityParents.learn(bench, "agility", Untouchable.class, 1);
  }
}
