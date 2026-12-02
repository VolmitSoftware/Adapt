package art.arcane.adapt.content.mutation.pairs.enchanting;

import java.util.concurrent.ConcurrentHashMap;
import java.util.UUID;
import java.util.Map;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Architect, second ability: Builder's Echo charges the off hand book from placed blocks. */
class BuildersEchoTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillArchitect.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  private static final Id SHARPNESS = Id.minecraft("sharpness");

  @Test
  void eightBlocksMakeOneChargeAtTheFirstLevel() {
    bench.ability("enchanting", "architect", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("enchanting", "architect", AbilitySlot.SECOND, BuildersEcho.class)).isNotNull();
    bench.player.inventory().setOffHand(Moves.book("sharpness", 1));

    lay(191);
    assertThat(level()).isEqualTo(1);
    lay(1);

    assertThat(level()).isEqualTo(2);
  }

  @Test
  void theTopLevelNeedsHalfTheBlocks() {
    bench.ability("enchanting", "architect", AbilitySlot.SECOND, 3);
    bench.player.inventory().setOffHand(Moves.book("sharpness", 1));

    lay(96);

    assertThat(level()).isEqualTo(2);
  }

  @Test
  void withoutABookBuildingChargesNothing() {
    bench.ability("enchanting", "architect", AbilitySlot.SECOND, 3);
    bench.player.inventory().setOffHand(FakeItem.of("torch"));

    lay(200);

    assertThat(bench.player.inventory().offHand().type()).isEqualTo(Id.minecraft("torch"));
  }

  @Test
  void placingAndBreakingOneBlockOverAndOverChargesNothing() {
    AdaptPorts.install(WorldDataPort.class, new Placements());
    try {
      bench.ability("enchanting", "architect", AbilitySlot.SECOND, 3);
      bench.player.inventory().setOffHand(Moves.book("sharpness", 1));

      for (int i = 0; i < 200; i++) {
        lay(1);
        bench.breakBlock(bench.world.blockAt(3, SignatureBench.Y, 0));
        bench.world.set(3, SignatureBench.Y, 0, "air");
      }

      assertThat(level()).isEqualTo(1);
    } finally {
      AdaptPorts.uninstall(WorldDataPort.class);
    }
  }

  /** Block placements kept in memory, so placed and broken blocks are remembered. */
  private static final class Placements implements WorldDataPort {
    private final Map<BlockPos, Placement> placements = new ConcurrentHashMap<>();

    @Override
    public double reportEarnings(BlockRef block) {
      return 1D;
    }

    @Override
    public double getEarningsMultiplier(BlockRef block) {
      return 1D;
    }

    @Override
    public Placement placement(BlockRef block) {
      return placements.get(block.pos());
    }

    @Override
    public void setPlacement(BlockRef block, Placement placement) {
      placements.put(block.pos(), placement);
    }

    @Override
    public void clearPlacement(BlockRef block) {
      placements.remove(block.pos());
    }

    @Override
    public UUID blockOwner(BlockRef block) {
      return null;
    }

    @Override
    public void setBlockOwner(BlockRef block, UUID owner) {
    }
  }

  private void lay(int blocks) {
    for (int i = 0; i < blocks; i++) {
      bench.world.set(3, SignatureBench.Y, 0, "stone");
      BlockRef block = bench.world.blockAt(3, SignatureBench.Y, 0);
      bench.adapt.post(new BlockPlaceEvent(bench.player, block, block.state(), block, FakeItem.of("stone"), Hand.MAIN_HAND));
    }
  }

  private int level() {
    return bench.player.inventory().offHand().storedEnchantments().get(SHARPNESS);
  }
}
