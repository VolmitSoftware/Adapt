package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Discovery, third ability: Brush Shot brushes out suspicious sand with an arrow. */
class BrushShotTest {
  private static final BlockPos SAND = new BlockPos(0, SignatureBench.Y, 8);

  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillDiscovery.class));
    archery = new Archery(bench);
    bench.world.set(SAND, FakeBlockState.of("suspicious_sand"));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anArrowBrushesTheSandOutAndBringsTheFind() {
    bench.ability("ranged", "discovery", AbilitySlot.THIRD, 1);
    int before = carried();

    archery.hitBlock(archery.loose(), SAND, BlockFace.NORTH);

    assertThat(bench.world.blockAt(SAND).type()).isEqualTo(Id.minecraft("sand"));
    assertThat(carried()).isGreaterThan(before);
  }

  @Test
  void suspiciousGravelTurnsToGravel() {
    bench.ability("ranged", "discovery", AbilitySlot.THIRD, 3);
    bench.world.set(SAND, FakeBlockState.of("suspicious_gravel"));

    archery.hitBlock(archery.loose(), SAND, BlockFace.NORTH);

    assertThat(bench.world.blockAt(SAND).type()).isEqualTo(Id.minecraft("gravel"));
  }

  @Test
  void plainSandIsLeftAlone() {
    bench.ability("ranged", "discovery", AbilitySlot.THIRD, 3);
    bench.world.set(SAND, FakeBlockState.of("sand"));
    int before = carried();

    archery.hitBlock(archery.loose(), SAND, BlockFace.NORTH);

    assertThat(carried()).isEqualTo(before);
  }

  private int carried() {
    int items = 0;
    for (ItemRef item : bench.player.inventory().contents()) {
      items += item == null || item.isEmpty() ? 0 : item.amount();
    }
    return items;
  }
}
