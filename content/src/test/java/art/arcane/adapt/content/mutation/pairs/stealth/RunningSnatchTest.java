package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Agility, second ability: Running Snatch pulls drops while you sprint at full Wind Up. */
class RunningSnatchTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillAgility.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aLongSprintPullsDropsAlongThePath() {
    bench.ability("stealth", "agility", AbilitySlot.SECOND, 1);
    bench.handler("stealth", "agility", AbilitySlot.SECOND, RunningSnatch.class).getConfig().windUpMillis = 0L;
    FakeItemEntity drop = PairTests.drop(bench, "emerald", 2, 1D);
    bench.player.setSprinting(true);

    PairTests.move(bench, 0D);

    assertThat(bench.player.inventory().contains(Id.minecraft("emerald"), 2)).isTrue();
    assertThat(drop.isValid()).isFalse();
  }

  @Test
  void walkingPullsNothing() {
    bench.ability("stealth", "agility", AbilitySlot.SECOND, 3);
    bench.handler("stealth", "agility", AbilitySlot.SECOND, RunningSnatch.class).getConfig().windUpMillis = 0L;
    PairTests.drop(bench, "emerald", 2, 1D);

    PairTests.move(bench, 0D);

    assertThat(bench.player.inventory().contains(Id.minecraft("emerald"), 1)).isFalse();
  }
}
