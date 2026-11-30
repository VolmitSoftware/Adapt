package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Nether, second ability: Nylium Bloom spreads nylium over netherrack from a fungus. */
class NyliumBloomTest {
  private static final Id CRIMSON_NYLIUM = Id.minecraft("crimson_nylium");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillNether.class));
    for (int x = -10; x <= 10; x++) {
      for (int z = -10; z <= 10; z++) {
        bench.world.set(new BlockPos(x, SignatureBench.Y - 1, z), FakeBlockState.of("netherrack"));
      }
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSneakUsedFungusBloomsNyliumOverThreeBlocksAtTheFirstLevel() {
    bench.ability("herbalism", "nether", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("herbalism", "nether", AbilitySlot.SECOND, NyliumBloom.class)).isNotNull();

    PlayerInteractEvent use = bloom();
    bench.advance(20);

    assertThat(use.isCancelled()).isTrue();
    assertThat(type(3, 0)).isEqualTo(CRIMSON_NYLIUM);
    assertThat(type(5, 0)).isEqualTo(Id.minecraft("netherrack"));
    assertThat(bench.count(Id.minecraft("crimson_fungus"))).isEqualTo(3);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelReachesSevenBlocks() {
    bench.ability("herbalism", "nether", AbilitySlot.SECOND, 3);

    bloom();
    bench.advance(40);

    assertThat(type(7, 0)).isEqualTo(CRIMSON_NYLIUM);
  }

  @Test
  void withoutSneakingNothingSpreads() {
    bench.ability("herbalism", "nether", AbilitySlot.SECOND, 3);
    bench.player.holding(new FakeItem(Id.minecraft("crimson_fungus"), 4));
    bench.player.setSneaking(false);

    HerbalismG2Tests.click(bench, bench.world.blockAt(0, SignatureBench.Y - 1, 0));
    bench.advance(40);

    assertThat(type(1, 0)).isEqualTo(Id.minecraft("netherrack"));
  }

  private PlayerInteractEvent bloom() {
    bench.player.holding(new FakeItem(Id.minecraft("crimson_fungus"), 4));
    bench.player.setSneaking(true);
    return HerbalismG2Tests.click(bench, bench.world.blockAt(0, SignatureBench.Y - 1, 0));
  }

  private Id type(int x, int z) {
    return bench.world.blockAt(x, SignatureBench.Y - 1, z).type();
  }
}
