package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class EmberLumberTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillAxes.class, "axes");
    NetherBench.disable(Id.adapt("axe/drop_to_inventory"));
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void logsDropAsCharcoalWhileYouBurn() {
    EmberLumber ability = nether.learn(AbilitySlot.SECOND, 1, EmberLumber.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    burningWithAxe();

    assertThat(NetherBench.dropped(nether.drop("oak_log", "oak_log"))).containsExactly(EmberLumber.CHARCOAL);
  }

  @Test
  void theTopLevelCharsEveryLog() {
    nether.learn(AbilitySlot.SECOND, 3, EmberLumber.class);
    burningWithAxe();

    assertThat(NetherBench.dropped(nether.drop("birch_log", "birch_log", "birch_log")))
        .containsExactly(EmberLumber.CHARCOAL, EmberLumber.CHARCOAL);
  }

  @Test
  void withoutFireLogsStayLogs() {
    nether.learn(AbilitySlot.SECOND, 3, EmberLumber.class);
    nether.bench.player.holding(FakeItem.tool("iron_axe", 250));

    assertThat(NetherBench.dropped(nether.drop("oak_log", "oak_log"))).containsExactly(Id.minecraft("oak_log"));
  }

  private void burningWithAxe() {
    nether.bench.player.holding(FakeItem.tool("iron_axe", 250));
    nether.bench.player.setFireTicks(100);
  }
}
