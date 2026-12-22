package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.ranged.RangedFetchShot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Rift, second ability: Rift Fetch sends what Fetch Shot reaches into the ender chest of a full inventory. */
class RiftFetchTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private static final BlockPos GROUND = new BlockPos(0, SignatureBench.Y - 1, 10);
  private static final Id DIRT = Id.minecraft("dirt");

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillRift.class));
    archery = new Archery(bench);
    bench.world.set(GROUND, FakeBlockState.of("stone"));
    bench.world.dropItem(new Vec3(0.5D, SignatureBench.Y, 10.5D), new FakeItem(DIRT, 20));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aFullInventorySendsTheDropsToTheEnderChest() {
    bench.ability("ranged", "rift", AbilitySlot.SECOND, 1);
    archery.learn("ranged", RangedFetchShot.ID, RangedFetchShot.class, 1);
    fill();

    archery.hitBlock(archery.loose(), GROUND, BlockFace.UP);
    bench.advance(5);

    assertThat(bench.player.enderChest().contains(DIRT, 16)).isTrue();
    assertThat(bench.player.enderChest().contains(DIRT, 17)).isFalse();
  }

  @Test
  void theTopLevelTakesTheWholePile() {
    bench.ability("ranged", "rift", AbilitySlot.SECOND, 3);
    archery.learn("ranged", RangedFetchShot.ID, RangedFetchShot.class, 1);
    fill();

    archery.hitBlock(archery.loose(), GROUND, BlockFace.UP);
    bench.advance(5);

    assertThat(bench.player.enderChest().contains(DIRT, 20)).isTrue();
  }

  @Test
  void withRoomInTheInventoryTheEnderChestStaysEmpty() {
    bench.ability("ranged", "rift", AbilitySlot.SECOND, 3);
    archery.learn("ranged", RangedFetchShot.ID, RangedFetchShot.class, 1);

    archery.hitBlock(archery.loose(), GROUND, BlockFace.UP);
    bench.advance(5);

    assertThat(bench.player.enderChest().contains(DIRT, 1)).isFalse();
  }

  private void fill() {
    for (int slot = 0; slot < 36; slot++) {
      if (bench.player.inventory().item(slot).isEmpty()) {
        bench.player.inventory().setItem(slot, new FakeItem(Id.minecraft("cobblestone"), 64));
      }
    }
  }
}
