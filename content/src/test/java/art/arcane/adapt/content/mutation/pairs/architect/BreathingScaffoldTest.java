package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Seaborne, second ability: Breathing Scaffold refills air beside your scaffold. */
class BreathingScaffoldTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "seaborne", SkillSeaborne.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void swimmingBesideYourPocketRefillsAir() {
    BreathingScaffold scaffold = rig.learn(AbilitySlot.SECOND, 1, BreathingScaffold.class);
    rig.bench.player.setSneaking(true);
    rig.bench.world.set(new BlockPos(1, SignatureBench.Y, 0), FakeBlockState.of("scaffolding"));
    BlockRef block = rig.bench.world.blockAt(1, SignatureBench.Y, 0);
    rig.bench.adapt.post(new BlockPlaceEvent(rig.bench.player, block, FakeBlockState.of("water"), block.relative(BlockFace.DOWN),
        FakeItem.of("scaffolding"), Hand.MAIN_HAND));
    rig.bench.player.setInWater(true);
    rig.bench.player.setRemainingAir(100);

    scaffold.onTick();
    rig.bench.advance(2);

    assertThat(rig.bench.player.remainingAir()).isEqualTo(130);
  }

  @Test
  void aDryScaffoldHoldsNoAir() {
    BreathingScaffold scaffold = rig.learn(AbilitySlot.SECOND, 3, BreathingScaffold.class);
    rig.bench.player.setSneaking(true);
    rig.place(1, SignatureBench.Y, 0, "scaffolding");
    rig.bench.player.setInWater(true);
    rig.bench.player.setRemainingAir(100);

    scaffold.onTick();
    rig.bench.advance(2);

    assertThat(rig.bench.player.remainingAir()).isEqualTo(100);
  }
}
