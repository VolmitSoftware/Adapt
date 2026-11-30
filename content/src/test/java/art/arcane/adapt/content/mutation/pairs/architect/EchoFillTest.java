package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Chronos, third ability: Echo Fill repeats a wand fill one layer out. */
class EchoFillTest {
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
  void aWandFillEchoesOneLayerFurtherOut() {
    rig.learn(AbilitySlot.THIRD, 1, EchoFill.class);
    rig.bench.upgrade("architect", MasterBuilder.class, 3);
    rig.bench.player.setSneaking(true);
    FakeItem stone = FakeItem.of("stone");
    stone.setAmount(32);
    rig.bench.player.inventory().setItem(4, stone);
    BlockRef face = rig.block(0, SignatureBench.Y, 3, "stone");
    BlockRef placed = rig.block(0, SignatureBench.Y, 4, "stone");

    rig.bench.adapt.post(new BlockPlaceEvent(rig.bench.player, placed, FakeBlockState.of("air"), face, FakeItem.of("stone"), Hand.MAIN_HAND));
    rig.bench.advance(60);

    assertThat(rig.bench.world.blockAt(0, SignatureBench.Y, 5).type()).isEqualTo(Id.minecraft("stone"));
  }

  @Test
  void anOrdinaryPlacementDoesNotEcho() {
    rig.learn(AbilitySlot.THIRD, 3, EchoFill.class);
    rig.bench.upgrade("architect", MasterBuilder.class, 3);
    rig.block(0, SignatureBench.Y, 3, "stone");

    rig.place(0, SignatureBench.Y, 4, "stone");
    rig.bench.advance(60);

    assertThat(rig.bench.world.blockAt(0, SignatureBench.Y, 5).isAir()).isTrue();
  }
}
