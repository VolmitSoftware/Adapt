package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Pickaxe, first ability: Burglar's Pick lifts sensed traps without setting them off. */
class BurglarsPickTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillPickaxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSneakingPickaxeLiftsATripwireHookAsAnItem() {
    bench.ability("stealth", "pickaxe", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("stealth", "pickaxe", AbilitySlot.FIRST, BurglarsPick.class)).isNotNull();
    bench.player.holding(bench.platform.host().items().create(Id.minecraft("iron_pickaxe")));
    bench.player.setSneaking(true);

    BlockBreakEvent broken = mine("tripwire_hook");

    assertThat(broken.isCancelled()).isTrue();
    assertThat(bench.world.blockAt(new BlockPos(2, SignatureBench.Y, 0)).isAir()).isTrue();
    assertThat(bench.player.inventory().contains(Id.minecraft("tripwire_hook"), 1)).isTrue();
  }

  @Test
  void sculkWaitsForTheTopLevel() {
    bench.ability("stealth", "pickaxe", AbilitySlot.FIRST, 1);
    bench.player.holding(bench.platform.host().items().create(Id.minecraft("iron_pickaxe")));
    bench.player.setSneaking(true);

    assertThat(mine("sculk_sensor").isCancelled()).isFalse();
  }

  private BlockBreakEvent mine(String type) {
    BlockPos pos = new BlockPos(2, SignatureBench.Y, 0);
    bench.world.set(pos, FakeBlockState.of(type));
    return bench.breakBlock(bench.world.blockAt(pos));
  }

  @Test
  void aPlainPickaxeDoesNotLiftSculkEvenAtTheTopLevel() {
    bench.ability("stealth", "pickaxe", AbilitySlot.FIRST, 3);
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
    bench.player.setSneaking(true);

    assertThat(mine("sculk_shrieker").isCancelled()).isFalse();
    assertThat(bench.player.inventory().contains(Id.minecraft("sculk_shrieker"), 1)).isFalse();
  }

  @Test
  void aSilkTouchPickaxeLiftsSculkAtTheTopLevel() {
    bench.ability("stealth", "pickaxe", AbilitySlot.FIRST, 3);
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250).enchant("silk_touch", 1));
    bench.player.setSneaking(true);

    assertThat(mine("sculk_sensor").isCancelled()).isTrue();
    assertThat(bench.player.inventory().contains(Id.minecraft("sculk_sensor"), 1)).isTrue();
  }

  @Test
  void aTrapInLandYouMayNotBreakIsNotLifted() {
    bench.ability("stealth", "pickaxe", AbilitySlot.FIRST, 1);
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
    bench.player.setSneaking(true);
    bench.platform.protection().deny(true);

    assertThat(mine("tripwire_hook").isCancelled()).isFalse();
    assertThat(bench.world.blockAt(new BlockPos(2, SignatureBench.Y, 0)).type()).isEqualTo(Id.minecraft("tripwire_hook"));
    assertThat(bench.player.inventory().contains(Id.minecraft("tripwire_hook"), 1)).isFalse();
  }
}
