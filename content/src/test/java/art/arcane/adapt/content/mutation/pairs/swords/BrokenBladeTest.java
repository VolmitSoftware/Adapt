package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.event.player.PlayerItemBreakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Unarmed, third ability: Broken Blade starts Combo Chain when the sword breaks mid fight. */
class BrokenBladeTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private final ItemRef sword = FakeItem.tool("iron_sword", 250);

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillUnarmed.class));
    bench.player.holding(sword);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSwordBreakingMidFightStartsTwoStacksAtTheFirstLevel() {
    UnbrokenCombo combo = learn(1);
    bench.kit.hit(bench.player, TargetingMob.monster(bench, 1.5D, 0.5D), 2D, false);

    bench.adapt.post(new PlayerItemBreakEvent(bench.player, sword));

    assertThat(combo.combo.stacks(bench.player, 3_000L, System.currentTimeMillis())).isEqualTo(2);
  }

  @Test
  void theTopLevelStartsFourStacks() {
    UnbrokenCombo combo = learn(3);
    bench.kit.hit(bench.player, TargetingMob.monster(bench, 1.5D, 0.5D), 2D, false);

    bench.adapt.post(new PlayerItemBreakEvent(bench.player, sword));

    assertThat(combo.combo.stacks(bench.player, 3_000L, System.currentTimeMillis())).isEqualTo(4);
  }

  @Test
  void aSwordBreakingOutsideAFightGivesNothing() {
    UnbrokenCombo combo = learn(3);

    bench.adapt.post(new PlayerItemBreakEvent(bench.player, sword));

    assertThat(combo.combo.stacks(bench.player, 3_000L, System.currentTimeMillis())).isZero();
  }

  @Test
  void aPickaxeBreakingMidFightGivesNothing() {
    UnbrokenCombo combo = learn(3);
    bench.kit.hit(bench.player, TargetingMob.monster(bench, 1.5D, 0.5D), 2D, false);

    bench.adapt.post(new PlayerItemBreakEvent(bench.player, FakeItem.tool("iron_pickaxe", 250)));

    assertThat(combo.combo.stacks(bench.player, 3_000L, System.currentTimeMillis())).isZero();
  }

  private UnbrokenCombo learn(int level) {
    bench.ability("swords", "unarmed", AbilitySlot.THIRD, level);
    assertThat(bench.handler("swords", "unarmed", AbilitySlot.THIRD, BrokenBlade.class)).isNotNull();
    return bench.upgrade("unarmed", UnbrokenCombo.class, 1);
  }
}
