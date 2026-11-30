package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.AxeBarkHide;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryXpResist;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.entity.AttributeOperation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Axes, third ability: Heartwood Ward pays saves with Bark Hide stacks. */
class HeartwoodWardTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillAxes.class));
    DiscoveryBench.learn(bench, "discovery", DiscoveryXpResist.ID, 1);
    bench.player.setLevel(30);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void barkHideStacksPayTheSaveBeforeLevels() {
    bench.ability("discovery", "axes", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("discovery", "axes", AbilitySlot.THIRD, HeartwoodWard.class)).isNotNull();
    bark(3);

    DiscoveryBench.nearlyFatal(bench);

    assertThat(bench.player.absorption()).isZero();
    assertThat(bench.player.level()).isEqualTo(26);
  }

  @Test
  void theTopLevelStretchesEachStack() {
    bench.ability("discovery", "axes", AbilitySlot.THIRD, 3);
    bark(3);

    DiscoveryBench.nearlyFatal(bench);

    assertThat(bench.player.absorption()).isZero();
    assertThat(bench.player.level()).isEqualTo(30);
  }

  @Test
  void withoutBarkHideTheSaveTakesLevels() {
    bench.ability("discovery", "axes", AbilitySlot.THIRD, 3);
    bench.player.setAbsorption(12D);

    DiscoveryBench.nearlyFatal(bench);

    assertThat(bench.player.level()).isEqualTo(20);
    assertThat(bench.player.absorption()).isEqualTo(12D);
  }

  private void bark(int stacks) {
    AdaptAttributeService.get().apply(bench.player, AxeBarkHide.ID.toString(), "bark", Attributes.MAX_ABSORPTION,
        stacks * 4D, AttributeOperation.ADD_VALUE);
    bench.advance(1);
    bench.player.setAbsorption(stacks * 4D);
  }
}
