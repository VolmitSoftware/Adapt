package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;

import java.util.ArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Hunter, second ability: Spawner Trophy drops the spawner mob's trophy materials. */
class SpawnerTrophyTest {
  private static final Id FLESH = Id.minecraft("rotten_flesh");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillHunter.class));
    bench.kit.mutate("pickaxe", "hunter");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aZombieSpawnerDropsRottenFlesh() {
    bench.kit.learn("pickaxe", "hunter", AbilitySlot.SECOND, 1);
    PickaxeKit.pickaxe(bench);

    breakSpawner();

    assertThat(bench.count(FLESH)).isPositive();
  }

  @Test
  void aSpawnerBrokenWithoutAPickaxeDropsNothingExtra() {
    bench.kit.learn("pickaxe", "hunter", AbilitySlot.SECOND, 3);
    bench.player.holding(FakeItem.tool("iron_shovel", 250));

    breakSpawner();

    assertThat(bench.count(FLESH)).isZero();
  }

  private void breakSpawner() {
    BlockRef spawner = bench.world.set(2, 60, 2, "spawner").blockAt(2, 60, 2);
    List<ItemEntityRef> items = new ArrayList<>();
    items.add(bench.world.createItemEntity(spawner.center().position(), FakeItem.of("cobblestone")));
    bench.adapt.post(new BlockDropItemEvent(bench.player, spawner, FakeBlockState.of("spawner"), items,
        Id.minecraft("zombie")));
  }
}
