package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Herbalism, third ability: Hand Pick drops plants whole. */
class HandPickTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "herbalism", SkillHerbalism.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void leavesBrokenByHandDropWhole() {
    rig.learn(AbilitySlot.THIRD, 1, HandPick.class);
    BlockRef leaves = rig.block(2, SignatureBench.Y, 2, "oak_leaves");

    BlockBreakEvent broken = rig.bench.breakBlock(leaves);

    assertThat(broken.dropItems()).isFalse();
    assertThat(rig.bench.count(Id.minecraft("oak_leaves"))).isEqualTo(1);
  }

  @Test
  void vinesNeedTheSecondLevel() {
    assertThat(HandPick.picks(Id.minecraft("vine"), 1)).isFalse();
    assertThat(HandPick.picks(Id.minecraft("vine"), 2)).isTrue();
    assertThat(HandPick.picks(Id.minecraft("moss_carpet"), 2)).isFalse();
    assertThat(HandPick.picks(Id.minecraft("moss_carpet"), 3)).isTrue();
  }
}
