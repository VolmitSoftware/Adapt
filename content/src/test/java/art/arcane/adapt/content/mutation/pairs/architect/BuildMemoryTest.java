package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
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
}
