package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlacements;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class EarthworksTest {
  private static final int Y = TemporaryTerrainTest.Y;
  private static final Earthworks.Rules SHOVEL_ONLY = new Earthworks.Rules(false, true, 1, 8);

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillArchitect.class, SkillChronos.class));
    bench.ability("architect", "chronos", AbilitySlot.FIRST, 1);
    for (int x = 3; x <= 5; x++) {
      bench.world.set(new BlockPos(x, Y, 0), FakeBlockState.of("dirt"));
    }
    bench.player.inventory().setItem(3, FakeItem.tool("iron_shovel", 250));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void softCellsAreDugWithTheHotbarShovel() {
    AtomicReference<BuildResult> result = new AtomicReference<>();

    assertThat(Earthworks.dig(TemporaryTerrainTest.owner(bench), bench.player, row(), SHOVEL_ONLY, result::set))
        .isTrue();
    bench.advance(3);

    assertThat(result.get().broken()).isEqualTo(3);
    for (BlockRef cell : row()) {
      assertThat(cell.isAir()).isTrue();
    }
    assertThat(bench.player.inventory().item(3).damage()).isEqualTo(3);
  }

  @Test
  void aPlacedBlockStopsTheDig() {
    FakePlacements placements = new FakePlacements();
    AdaptPorts.install(WorldDataPort.class, placements);
    placements.setPlacement(bench.world.blockAt(4, Y, 0),
        new WorldDataPort.Placement((int) (System.currentTimeMillis() / 1000L), 0, 0));

    Earthworks.dig(TemporaryTerrainTest.owner(bench), bench.player, row(), SHOVEL_ONLY, (BuildResult ignored) -> {
    });
    bench.advance(3);

    assertThat(bench.world.blockAt(3, Y, 0).isAir()).isTrue();
    assertThat(bench.world.blockAt(4, Y, 0).isAir()).isFalse();
    assertThat(bench.world.blockAt(5, Y, 0).isAir()).isFalse();
  }

  @Test
  void aProtectedBlockIsSkippedAndTheRestDug() {
    Protector claim = TemporaryTerrainTest.refusing(ProtectionCheck.BLOCK_BREAK, bench.world.blockAt(4, Y, 0));
    AdaptApi.protection().register(claim);
    try {
      Earthworks.dig(TemporaryTerrainTest.owner(bench), bench.player, row(), SHOVEL_ONLY, (BuildResult ignored) -> {
      });
      bench.advance(3);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(bench.world.blockAt(3, Y, 0).isAir()).isTrue();
    assertThat(bench.world.blockAt(4, Y, 0).isAir()).isFalse();
    assertThat(bench.world.blockAt(5, Y, 0).isAir()).isTrue();
  }

  @Test
  void hardCellsNeedTheRuleAndAHotbarPickaxe() {
    BlockRef stone = bench.world.blockAt(6, Y, 0);
    bench.world.set(stone.pos(), FakeBlockState.of("stone"));

    assertThat(Earthworks.dig(TemporaryTerrainTest.owner(bench), bench.player, List.of(stone), SHOVEL_ONLY,
        (BuildResult ignored) -> {
        })).isFalse();

    bench.player.inventory().setItem(5, FakeItem.tool("iron_pickaxe", 250));
    Earthworks.dig(TemporaryTerrainTest.owner(bench), bench.player, List.of(stone), new Earthworks.Rules(true, true, 1, 8),
        (BuildResult ignored) -> {
        });
    bench.advance(2);

    assertThat(stone.isAir()).isTrue();
  }

  private List<BlockRef> row() {
    return List.of(bench.world.blockAt(3, Y, 0), bench.world.blockAt(4, Y, 0), bench.world.blockAt(5, Y, 0));
  }
}
