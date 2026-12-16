package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.architect.upgraded.WreckingHand;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.item.ToolKind;
import art.arcane.adapt.content.skill.SkillPickaxes;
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

/** Architect leading Pickaxe, third ability: Kiln Eraser fires the blocks you erase with a pickaxe. */
class KilnEraserTest {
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
  void cancelledBreakCannotFireSandAlreadyInTheBackpack() {
    rig.learn(AbilitySlot.THIRD, 1, KilnEraser.class);
    rig.bench.upgrade("architect", WreckingHand.class, 3);
    BlockRef sand = rig.place(0, SignatureBench.Y, 3, "sand");
    rig.bench.player.holding(FakeItem.tool("iron_pickaxe", 250).withToolActions(ToolKind.PICKAXE));
    rig.bench.player.inventory().addItem(FakeItem.of("sand"));
    rig.bench.adapt.bus().register(this, BlockBreakEvent.class, EventPriority.HIGHEST, e -> e.setCancelled(true));

    rig.bench.breakBlock(sand);
    rig.bench.advance(2);

    assertThat(rig.bench.count(Id.minecraft("glass"))).isZero();
    assertThat(rig.bench.count(Id.minecraft("sand"))).isOne();
  }

  @Test
  void erasedSandComesBackAsGlass() {
    rig.learn(AbilitySlot.THIRD, 1, KilnEraser.class);
    rig.bench.upgrade("architect", WreckingHand.class, 3);
    BlockRef sand = rig.place(0, SignatureBench.Y, 3, "sand");
    rig.bench.player.holding(FakeItem.tool("iron_pickaxe", 250).withToolActions(ToolKind.PICKAXE));

    rig.bench.breakBlock(sand);
    rig.bench.advance(2);

    assertThat(rig.bench.count(Id.minecraft("glass"))).isEqualTo(1);
    assertThat(rig.bench.count(Id.minecraft("sand"))).isZero();
  }

  @Test
  void theKilnTableCoversTheSpecsBlocks() {
    assertThat(KilnEraser.fired(Id.minecraft("cobblestone"))).isEqualTo(Id.minecraft("stone"));
    assertThat(KilnEraser.fired(Id.minecraft("clay"))).isEqualTo(Id.minecraft("terracotta"));
    assertThat(KilnEraser.fired(Id.minecraft("oak_planks"))).isNull();
  }
}
