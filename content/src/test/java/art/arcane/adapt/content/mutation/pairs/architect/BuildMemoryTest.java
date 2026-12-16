package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.testkit.FakePlayer;
import java.util.ArrayList;
import java.util.List;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Chronos, first ability: Build Memory restores blasted placements. */
class BuildMemoryTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "chronos", SkillChronos.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void anItemAlreadyClaimedByTheBreakerCannotAlsoRegrow() {
    rig.learn(AbilitySlot.FIRST, 1, BuildMemory.class);
    BlockRef wall = rig.place(3, SignatureBench.Y, 3, "diamond_block");
    rig.bench.adapt.post(new BlockBreakEvent(other(), wall, false, 0));
    wall.setType(Id.minecraft("air"), false);
    rig.bench.advance(30 * 20 + 1);
    assertThat(wall.isAir()).isTrue();
  }

  @Test
  void aBlastedBlockOfYoursComesBackAfterTheDelay() {
    rig.learn(AbilitySlot.FIRST, 1, BuildMemory.class);
    BlockRef wall = rig.place(3, SignatureBench.Y, 3, "stone");
    List<BlockRef> blasted = new ArrayList<>(List.of(wall));

    EntityExplodeEvent blast = rig.bench.adapt.post(new EntityExplodeEvent(rig.zombie(3.5D, SignatureBench.Y, 5.5D), wall.location(), blasted, 1F));

    assertThat(blast.blocks()).isEmpty();
    assertThat(wall.isAir()).isTrue();
    rig.bench.advance(30 * 20 + 1);
    assertThat(wall.type()).isEqualTo(Id.minecraft("stone"));
  }

  @Test
  void aBlastedChestIsLeftToTheBlastWithItsContents() {
    rig.learn(AbilitySlot.FIRST, 3, BuildMemory.class);
    BlockRef chest = rig.place(3, SignatureBench.Y, 3, "chest");
    chest.container().setItem(0, FakeItem.of("diamond"));
    List<BlockRef> blasted = new ArrayList<>(List.of(chest));

    EntityExplodeEvent blast = rig.bench.adapt.post(new EntityExplodeEvent(rig.zombie(3.5D, SignatureBench.Y, 5.5D), chest.location(), blasted, 1F));

    assertThat(blast.blocks()).containsExactly(chest);
    assertThat(chest.container().item(0).type()).isEqualTo(Id.minecraft("diamond"));
  }

  @Test
  void ordinaryBlocksAreLeftToTheBlast() {
    rig.learn(AbilitySlot.FIRST, 3, BuildMemory.class);
    BlockRef wall = rig.block(3, SignatureBench.Y, 3, "stone");
    List<BlockRef> blasted = new ArrayList<>(List.of(wall));

    EntityExplodeEvent blast = rig.bench.adapt.post(new EntityExplodeEvent(rig.zombie(3.5D, SignatureBench.Y, 5.5D), wall.location(), blasted, 1F));

    assertThat(blast.blocks()).containsExactly(wall);
  }
  @Test
  void anotherPlayerBreakingYourOreGetsNoXpWhileItIsRestored() {
    rig.learn(AbilitySlot.FIRST, 1, BuildMemory.class);
    BlockRef ore = rig.place(3, SignatureBench.Y, 3, "diamond_ore");

    BlockBreakEvent mined = breakAs(other(), ore, 7);

    assertThat(mined.dropItems()).isFalse();
    assertThat(mined.experience()).isZero();
  }

  @Test
  void aBlockIsNotRestoredWhereYouMayNoLongerBuild() {
    rig.learn(AbilitySlot.FIRST, 1, BuildMemory.class);
    BlockRef wall = rig.place(3, SignatureBench.Y, 3, "stone");

    breakAs(other(), wall, 0);
    rig.bench.platform.protection().deny(true);
    rig.bench.advance(30 * 20 + 1);

    assertThat(wall.isAir()).isTrue();
  }

  @Test
  void aRestoredBlockKeepsItsFirstPlacementTimeAndIsForgottenOnSchedule() throws InterruptedException {
    BuildMemory memory = rig.learn(AbilitySlot.FIRST, 1, BuildMemory.class);
    memory.getConfig().rememberMillisByLevel = new long[]{1_000L, 1_000L, 1_000L};
    memory.getConfig().delayMillisByLevel = new long[]{50L, 50L, 50L};
    BlockRef wall = rig.place(3, SignatureBench.Y, 3, "stone");
    FakePlayer griefer = other();

    Thread.sleep(600L);
    breakAs(griefer, wall, 0);
    rig.bench.advance(2);
    assertThat(wall.type()).isEqualTo(Id.minecraft("stone"));
    Thread.sleep(600L);
    breakAs(griefer, wall, 0);
    rig.bench.advance(2);

    assertThat(wall.isAir()).isTrue();
  }

  private FakePlayer other() {
    return rig.bench.platform.player("Griefer", 3.5D, SignatureBench.Y, 6.5D);
  }

  /** Posts the break as {@code breaker} and clears the block, as the server does once nothing cancelled it. */
  private BlockBreakEvent breakAs(FakePlayer breaker, BlockRef block, int experience) {
    BlockBreakEvent mined = rig.bench.adapt.post(new BlockBreakEvent(breaker, block, true, experience));
    block.setType(Id.minecraft("air"), false);
    return mined;
  }
}
