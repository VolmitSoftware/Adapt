package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.engine.mutation.MutatedSkill;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class NetherHunterRegistrationTest {
  @Test
  void everySlotSurvivesTheComponentRegistrar(@TempDir Path data) {
    NetherBench nether = new NetherBench(data, SkillHunter.class, "hunter");
    try {
      nether.mutateOnly();
      MutatedSkill skill = nether.bench.kit.mutated("nether", "hunter");
      assertThat(skill.getSignatures()).extracting(s -> s.getClass().getName())
          .containsExactly(HuntingSkull.class.getName(), FirebrandQuarry.class.getName(), KindledRamp.class.getName());
      for (AbilitySlot slot : AbilitySlot.values()) {
        assertThat(skill.getMutationAdaptation(slot)).as(slot.name()).isNotNull();
      }
      assertThat(nether.bench.adapt.handlerFailures()).isEmpty();
    } finally {
      nether.close();
    }
  }
}
