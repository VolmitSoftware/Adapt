package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.HunterResistance;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.EternalPick;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Pickaxe, third ability: Hard Hide turns a hit while mining into a Stone Skin stack. */
class HardHideTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "pickaxe", SkillPickaxes.class);
    hunter.bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
    ((AdaptationConfig) hunter.bench.registry.getAdaptation(HunterResistance.ID).getConfig()).enabled = false;
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void naturalOreArmsTheGuardBeforeTheFirstHit() {
    hunter.learn(AbilitySlot.THIRD, 3);
    hunter.bench.upgrade("pickaxe", EternalPick.class, 1);
    hunter.bench.world.set(new BlockPos(1, SignatureBench.Y, 1), FakeBlockState.of("diamond_ore"));
    hunter.bench.breakBlock(hunter.bench.world.blockAt(1, SignatureBench.Y, 1));
    assertThat(hunter.bench.player.hasEffect(HunterKit.RESISTANCE)).isTrue();
  }

  @Test
  void aHitRightAfterMiningHardensYou() {
    hunter.learn(AbilitySlot.THIRD, 1);
    hunter.bench.upgrade("pickaxe", EternalPick.class, 1);
    mine();

    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);

    assertThat(hunter.bench.player.hasEffect(HunterKit.RESISTANCE)).isTrue();
  }

  @Test
  void aHitWithoutMiningLeavesYouSoft() {
    hunter.learn(AbilitySlot.THIRD, 3);
    hunter.bench.upgrade("pickaxe", EternalPick.class, 1);

    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);

    assertThat(hunter.bench.player.hasEffect(HunterKit.RESISTANCE)).isFalse();
  }

  @Test
  void withoutEternalPickNothingHardens() {
    hunter.learn(AbilitySlot.THIRD, 3);
    mine();
    hunter.bench.player.removeEffect(HunterKit.RESISTANCE);

    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);

    assertThat(hunter.bench.player.hasEffect(HunterKit.RESISTANCE)).isFalse();
  }

  private void mine() {
    hunter.bench.world.set(new BlockPos(1, SignatureBench.Y, 1), FakeBlockState.of("stone"));
    hunter.bench.breakBlock(hunter.bench.world.blockAt(1, SignatureBench.Y, 1));
    hunter.bench.player.removeEffect(HunterKit.RESISTANCE);
  }
}
