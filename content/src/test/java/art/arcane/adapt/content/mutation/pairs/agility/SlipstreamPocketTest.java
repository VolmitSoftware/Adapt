package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillRift;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Rift, second ability: Slipstream Pocket sends drops you slide past to the ender chest. */
class SlipstreamPocketTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillRift.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSlidePastADropSendsItToTheEnderChest() {
    learn(1);
    bench.world.dropItem(bench.player.location().position().add(1D, 0D, 1D), new FakeItem(Id.minecraft("diamond"), 2));

    AgilityParents.slide(bench);

    assertThat(bench.player.enderChest().contains(Id.minecraft("diamond"), 2)).isTrue();
  }

  @Test
  void aDropOutOfReachStaysPut() {
    learn(1);
    bench.world.dropItem(bench.player.location().position().add(8D, 0D, 8D), new FakeItem(Id.minecraft("diamond"), 2));

    AgilityParents.slide(bench);

    assertThat(bench.player.enderChest().contains(Id.minecraft("diamond"), 1)).isFalse();
  }

  private void learn(int level) {
    bench.ability("agility", "rift", AbilitySlot.SECOND, level);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
  }
}
