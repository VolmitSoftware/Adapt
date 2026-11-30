package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryXpResist;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Architect, second ability: Rubble Payment pays saves with building blocks. */
class RubblePaymentTest {
  private static final Id COBBLESTONE = Id.minecraft("cobblestone");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillArchitect.class));
    DiscoveryBench.learn(bench, "discovery", DiscoveryXpResist.ID, 1);
    bench.player.setLevel(30);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void enoughBlocksPayTheSaveInsteadOfLevels() {
    bench.ability("discovery", "architect", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("discovery", "architect", AbilitySlot.SECOND, RubblePayment.class)).isNotNull();
    stone(64, 64, 64);

    DiscoveryBench.nearlyFatal(bench);

    assertThat(bench.player.level()).isEqualTo(30);
    assertThat(bench.count(COBBLESTONE)).isEqualTo(192 - 160);
  }

  @Test
  void theTopLevelTakesFewerBlocks() {
    bench.ability("discovery", "architect", AbilitySlot.SECOND, 3);
    stone(64, 64);

    DiscoveryBench.nearlyFatal(bench);

    assertThat(bench.count(COBBLESTONE)).isEqualTo(128 - 80);
  }

  @Test
  void tooFewBlocksLeaveTheLevelPrice() {
    bench.ability("discovery", "architect", AbilitySlot.SECOND, 3);
    stone(20);

    DiscoveryBench.nearlyFatal(bench);

    assertThat(bench.player.level()).isEqualTo(20);
    assertThat(bench.count(COBBLESTONE)).isEqualTo(20);
  }

  private void stone(int... stacks) {
    for (int amount : stacks) {
      bench.player.inventory().addItem(new FakeItem(COBBLESTONE, amount));
    }
  }
}
