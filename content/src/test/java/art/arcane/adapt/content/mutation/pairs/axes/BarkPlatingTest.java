package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.engine.mutation.engine.MutationAdaptation;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Golemancy, third ability: Bark Plating pads your nearest golem while you chop. */
class BarkPlatingTest {
  @TempDir
  Path data;

  private AxesBench axes;
  private AxesMob golem;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillGolemancy.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    golem = AxesMob.pet(axes.bench.platform, axes.bench.player, 4.5D, 0.5D);
    golem.trait(EntityTrait.GOLEM);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void eachLogPlatesTheGolemUpToTheCap() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.THIRD, 1);

    chop(1);
    assertThat(golem.absorption()).isEqualTo(2D);
    chop(6);

    assertThat(golem.absorption()).isEqualTo(8D);
  }

  @Test
  void theTopLevelPlatesThicker() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.THIRD, 3);

    chop(5);

    assertThat(golem.absorption()).isEqualTo(16D);
  }

  @Test
  void platingTheGolemLands() {
    MutationAdaptation ability = axes.bench.ability("axes", "golemancy", AbilitySlot.THIRD, 1);
    BarkPlating plating = axes.bench.handler("axes", "golemancy", AbilitySlot.THIRD, BarkPlating.class);

    Outcome outcome = plating.run(new BlockUse(axes.bench.player, ability, plating.getSlot(), 1, null, axes.bench.player.location()));

    assertThat(outcome.landed()).isTrue();
  }

  @Test
  void withoutTheAbilityTheGolemStaysBare() {
    axes.bench.kit.mutate("axes", "golemancy");

    chop(3);

    assertThat(golem.absorption()).isZero();
  }

  private void chop(int logs) {
    for (int i = 0; i < logs; i++) {
      axes.chop(2, 61, 0, "oak_log");
    }
  }
}
