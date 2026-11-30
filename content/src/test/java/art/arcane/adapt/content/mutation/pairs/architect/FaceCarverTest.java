package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ToolKind;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Pickaxe, first ability: Face Carver mines the wand face with an off-hand pickaxe. */
class FaceCarverTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "pickaxe", SkillPickaxes.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aSwingAtTheFaceMinesItOneDeepUpToTheLevel() {
    rig.learn(AbilitySlot.FIRST, 1, FaceCarver.class);
    rig.bench.upgrade("architect", MasterBuilder.class, 3);
    face();
    rig.bench.player.setSneaking(true);
    rig.bench.player.inventory().setOffHand(FakeItem.tool("iron_pickaxe", 250).withToolActions(ToolKind.PICKAXE));

    swing();

    assertThat(mined()).isEqualTo(4);
  }

  @Test
  void withoutAPickaxeTheSwingDoesNothing() {
    rig.learn(AbilitySlot.FIRST, 3, FaceCarver.class);
    rig.bench.upgrade("architect", MasterBuilder.class, 3);
    face();
    rig.bench.player.setSneaking(true);

    swing();

    assertThat(mined()).isZero();
  }

  private void face() {
    for (int x = -1; x <= 1; x++) {
      for (int y = 0; y <= 1; y++) {
        rig.block(x, SignatureBench.Y + y, 3, "stone");
      }
    }
    rig.bench.player.holding(FakeItem.of("stone"));
  }

  private void swing() {
    rig.bench.adapt.post(new PlayerInteractEvent(rig.bench.player, InteractAction.LEFT_CLICK_BLOCK, Hand.MAIN_HAND,
        rig.bench.player.inventory().mainHand(), rig.bench.world.blockAt(0, SignatureBench.Y, 3), BlockFace.NORTH, null,
        UseResult.DEFAULT, UseResult.DEFAULT));
  }

  private int mined() {
    int air = 0;
    for (int x = -1; x <= 1; x++) {
      for (int y = 0; y <= 1; y++) {
        air += rig.bench.world.blockAt(x, SignatureBench.Y + y, 3).isAir() ? 1 : 0;
      }
    }
    return air;
  }
}
