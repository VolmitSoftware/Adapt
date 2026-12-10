package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Pickaxe, second ability: Ore Taglock tags an ore with a pearl and mines it when the pearl is thrown. */
class OreTaglockTest {
  private static final Id PEARL = Id.minecraft("ender_pearl");
  private static final Id IRON_ORE = Id.minecraft("iron_ore");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillPickaxes.class));
    bench.player.inventory().setOffHand(new FakeItem(Id.minecraft("iron_pickaxe"), 1));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aTaggedOreThrownAtTheFirstLevelLandsInTheInventory() {
    bench.ability("rift", "pickaxe", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("rift", "pickaxe", AbilitySlot.SECOND, OreTaglock.class)).isNotNull();
    BlockRef ore = ore(10);

    PlayerInteractEvent tag = tag(ore);
    assertThat(tag.isCancelled()).isTrue();
    assertThat(bench.player.inventory().mainHand().displayName()).contains("Ore Taglock");

    PlayerInteractEvent toss = toss();

    assertThat(toss.useItem()).isEqualTo(UseResult.DENY);
    assertThat(ore.isAir()).isTrue();
    assertThat(bench.count(IRON_ORE)).isEqualTo(1);
    assertThat(bench.count(PEARL)).isZero();
    assertThat(bench.player.launched()).isEmpty();
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void anOrePastTheFirstLevelRangeIsOnlyReachedAtTheTopLevel() {
    bench.ability("rift", "pickaxe", AbilitySlot.SECOND, 1);
    BlockRef ore = ore(28);
    tag(ore);

    toss();
    assertThat(ore.type()).isEqualTo(IRON_ORE);

    bench.kit.learn("rift", "pickaxe", AbilitySlot.SECOND, 3);
    toss();
    assertThat(ore.isAir()).isTrue();
  }

  @Test
  void withoutAPickaxeTheOreStaysAndThePearlIsKept() {
    bench.ability("rift", "pickaxe", AbilitySlot.SECOND, 3);
    bench.player.inventory().setOffHand(FakeItem.empty());
    BlockRef ore = ore(6);
    tag(ore);

    toss();

    assertThat(ore.type()).isEqualTo(IRON_ORE);
    assertThat(bench.count(PEARL)).isEqualTo(1);
  }

  @Test
  void aPearlWhoseOreWasMinedTurnsBackIntoAPlainPearl() {
    bench.ability("rift", "pickaxe", AbilitySlot.SECOND, 3);
    BlockRef ore = ore(6);
    tag(ore);
    ore.setType(Id.minecraft("stone"), false);

    toss();

    assertThat(RiftTaglockMarks.isPlainPearl(bench.player.inventory().mainHand())).isTrue();
    assertThat(bench.count(PEARL)).isEqualTo(1);
  }

  @Test
  void aMarkedPearlCanBeMarkedForAnotherOre() {
    bench.ability("rift", "pickaxe", AbilitySlot.SECOND, 3);
    tag(ore(6));
    BlockRef second = ore(8);

    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.LEFT_CLICK_BLOCK, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), second, BlockFace.NORTH, null, null, null));

    assertThat(RiftTaglockMarks.target(bench.player.inventory().mainHand(), "ore")).isEqualTo(RiftTaglockMarks.block(second));
  }

  @Test
  void aPlayerWhoHasNotLearnedItCannotTagAnOre() {
    bench.kit.mutate("rift", "pickaxe");
    BlockRef ore = ore(6);

    assertThat(tag(ore).isCancelled()).isFalse();
    assertThat(RiftTaglockMarks.target(bench.player.inventory().mainHand(), "ore")).isNull();
  }

  private BlockRef ore(int z) {
    BlockPos pos = new BlockPos(0, SignatureBench.Y, z);
    bench.world.set(pos, FakeBlockState.of("iron_ore"));
    return bench.world.blockAt(pos.x(), pos.y(), pos.z());
  }

  private PlayerInteractEvent tag(BlockRef block) {
    bench.player.setSneaking(true);
    bench.player.holding(new FakeItem(PEARL, 1));
    return bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.LEFT_CLICK_BLOCK, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), block, BlockFace.NORTH, null, null, null));
  }

  private PlayerInteractEvent toss() {
    bench.player.setSneaking(false);
    return bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }
}
