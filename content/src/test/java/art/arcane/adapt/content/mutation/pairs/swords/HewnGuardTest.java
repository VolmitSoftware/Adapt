package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.AxeBarkHide;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillSwords;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Axes, third ability: Hewn Guard turns sword kills into Bark Hide stacks. */
class HewnGuardTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillAxes.class));
    Kills.sword(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSwordKillAddsABarkHideStack() {
    AxeBarkHide bark = learn(1);

    Kills.kill(bench, Kills.zombie(bench, 2.5D, 0.5D));

    assertThat(bark.states.get(bench.player.uuid()).stacks()).isEqualTo(1);
    assertThat(bench.player.absorption()).isGreaterThan(0D);
  }

  @Test
  void killsStopAtTheLevelsStackCap() {
    AxeBarkHide bark = learn(1);

    for (int i = 0; i < 4; i++) {
      Kills.kill(bench, Kills.zombie(bench, 2.5D, 0.5D + i));
    }

    assertThat(bark.states.get(bench.player.uuid()).stacks()).isEqualTo(2);
  }

  @Test
  void withoutTheAbilityKillsAddNoBark() {
    bench.kit.mutate("swords", "axes");
    AxeBarkHide bark = barkHide();

    Kills.kill(bench, Kills.zombie(bench, 2.5D, 0.5D));

    assertThat(bark.states.get(bench.player.uuid())).isNull();
  }

  private AxeBarkHide learn(int level) {
    bench.ability("swords", "axes", AbilitySlot.THIRD, level);
    assertThat(bench.handler("swords", "axes", AbilitySlot.THIRD, HewnGuard.class)).isNotNull();
    return barkHide();
  }

  private AxeBarkHide barkHide() {
    AxeBarkHide bark = PairAbility.owned(AxeBarkHide.ID, AxeBarkHide.class);
    return Kills.original(bench, "axes", AxeBarkHide.ID, AxeBarkHide.class, bark.getMaxLevel());
  }
}
