package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillPickaxes;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Pickaxe, third ability: Quarry Legs keeps Resistance on a sprint after mining. */
class QuarryLegsTest {
  private static final Id RESISTANCE = Id.minecraft("resistance");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillPickaxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void sprintingOffAfterMiningKeepsResistance() {
    learn(1);
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
    bench.world.set(0, SignatureBench.Y, 2, "stone");
    bench.breakBlock(bench.world.blockAt(0, SignatureBench.Y, 2));

    sprint();

    assertThat(bench.player.effect(RESISTANCE).durationTicks()).isEqualTo(80);
  }

  @Test
  void sprintingWithoutMiningGivesNothing() {
    learn(3);

    sprint();

    assertThat(bench.player.hasEffect(RESISTANCE)).isFalse();
  }

  private void sprint() {
    bench.player.setSprinting(true);
    bench.adapt.post(new PlayerToggleSprintEvent(bench.player, true));
  }

  private void learn(int level) {
    bench.ability("agility", "pickaxe", AbilitySlot.THIRD, level);
  }
}
