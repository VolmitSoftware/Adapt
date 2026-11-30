package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.item.ToolKind;
import art.arcane.adapt.content.skill.SkillExcavation;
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

/** Architect leading Excavation, first ability: Ground Sourced refills your last soft block from the ground. */
class GroundSourcedTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "excavation", SkillExcavation.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void placingTheLastDirtDigsMoreFromTheGroundWithTheHotbarShovel() {
    rig.learn(AbilitySlot.FIRST, 1, GroundSourced.class);
    rig.bench.player.inventory().setItem(1, FakeItem.tool("iron_shovel", 250).withToolActions(ToolKind.SHOVEL));
    BlockRef ground = rig.block(2, SignatureBench.Y - 1, 0, "dirt");

    rig.place(0, SignatureBench.Y, 2, "dirt");
    rig.bench.advance(2);

    assertThat(ground.isAir()).isTrue();
    assertThat(rig.bench.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("dirt"));
  }

  @Test
  void withoutAShovelNothingIsDug() {
    rig.learn(AbilitySlot.FIRST, 1, GroundSourced.class);
    BlockRef ground = rig.block(2, SignatureBench.Y - 1, 0, "dirt");

    rig.place(0, SignatureBench.Y, 2, "dirt");
    rig.bench.advance(2);

    assertThat(ground.isAir()).isFalse();
  }
}
