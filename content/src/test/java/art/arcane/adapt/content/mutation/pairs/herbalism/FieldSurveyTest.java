package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Discovery, second ability: Field Survey outlines ripe crops near you. */
class FieldSurveyTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FieldSurvey survey;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillDiscovery.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void ripeCropsAroundYouAreOutlined() {
    learn(1);
    bench.upgrade("herbalism", Wildgrowth.class, 1);
    field("7");

    survey.onTick();

    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void unripeCropsAreLeftDark() {
    learn(3);
    bench.upgrade("herbalism", Wildgrowth.class, 1);
    field("2");

    survey.onTick();

    assertThat(bench.player.heardSounds()).isEmpty();
  }

  @Test
  void withoutWildgrowthNothingIsSurveyed() {
    learn(3);
    field("7");

    survey.onTick();

    assertThat(bench.player.heardSounds()).isEmpty();
  }

  private void learn(int level) {
    bench.ability("herbalism", "discovery", AbilitySlot.SECOND, level);
    survey = bench.handler("herbalism", "discovery", AbilitySlot.SECOND, FieldSurvey.class);
  }

  private void field(String age) {
    for (int x = -16; x <= 16; x++) {
      for (int z = -16; z <= 16; z++) {
        bench.world.set(new BlockPos(x, SignatureBench.Y, z), FakeBlockState.of("wheat").with("age", age));
      }
    }
  }
}
