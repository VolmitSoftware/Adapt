package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryCartographerPulse;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Architect, first ability: Pulse Chalk Line draws a guide and lays a road on it. */
class PulseChalkLineTest {
  private static final int GROUND = SignatureBench.Y - 1;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillArchitect.class));
    DiscoveryBench.learn(bench, "discovery", DiscoveryCartographerPulse.ID, 1);
    bench.world.nearestStructure(Id.minecraft("jigsaw"), new Loc(bench.world, 500D, 70D, 0.5D));
    for (int x = -2; x <= 70; x++) {
      bench.world.set(new BlockPos(x, GROUND, 0), FakeBlockState.of("grass_block"));
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aPulseDrawsTheGuide() {
    bench.ability("discovery", "architect", AbilitySlot.FIRST, 1);

    DiscoveryBench.pulse(bench);

    assertThat(DiscoveryBench.cued(bench)).isTrue();
  }

  @Test
  void theSecondLevelLaysARoadFromAPlacedBlock() {
    bench.ability("discovery", "architect", AbilitySlot.FIRST, 2);
    DiscoveryBench.pulse(bench);
    bench.player.inventory().addItem(new FakeItem(Id.minecraft("cobblestone"), 32));
    bench.world.set(new BlockPos(2, GROUND, 0), FakeBlockState.of("cobblestone"));

    place(2);

    assertThat(bench.world.blockAt(5, GROUND + 1, 0).type()).isEqualTo(Id.minecraft("cobblestone"));
    assertThat(bench.world.blockAt(5, GROUND, 0).type()).isEqualTo(Id.minecraft("grass_block"));
  }

  @Test
  void theRoadNeverReplacesTheGroundUnderIt() {
    for (int x = -2; x <= 70; x++) {
      bench.world.set(new BlockPos(x, GROUND, 0), FakeBlockState.of("bedrock"));
    }
    bench.ability("discovery", "architect", AbilitySlot.FIRST, 2);
    DiscoveryBench.pulse(bench);
    bench.player.inventory().addItem(new FakeItem(Id.minecraft("cobblestone"), 32));

    place(2);

    for (int x = 3; x <= 10; x++) {
      assertThat(bench.world.blockAt(x, GROUND, 0).type()).isEqualTo(Id.minecraft("bedrock"));
    }
  }

  @Test
  void theFirstLevelLaysNoRoad() {
    bench.ability("discovery", "architect", AbilitySlot.FIRST, 1);
    DiscoveryBench.pulse(bench);
    bench.player.inventory().addItem(new FakeItem(Id.minecraft("cobblestone"), 32));

    place(2);

    assertThat(bench.world.blockAt(5, GROUND, 0).type()).isEqualTo(Id.minecraft("grass_block"));
  }

  private void place(int x) {
    bench.adapt.post(new BlockPlaceEvent(bench.player, bench.world.blockAt(x, GROUND, 0), FakeBlockState.of("grass_block"),
        bench.world.blockAt(x, GROUND - 1, 0), new FakeItem(Id.minecraft("cobblestone"), 1), Hand.MAIN_HAND));
  }
}
