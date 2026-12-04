package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Pickaxe, first ability: Spawner Hunt frees a spawner after enough of its mobs fall. */
class SpawnerHuntTest {
  private static final BlockPos SPAWNER = new BlockPos(3, SignatureBench.Y, 3);

  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "pickaxe", SkillPickaxes.class);
    hunter.bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
    hunter.bench.world.set(SPAWNER, FakeBlockState.of("spawner"));
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void twentyKillsAtTheTopLevelFreeTheSpawner() {
    hunter.learn(AbilitySlot.FIRST, 3);
    killFromSpawner(20);

    assertThat(spawnerDropped()).isTrue();
  }

  @Test
  void eachCountedKillShowsTheCountAgainstWhatTheSpawnerNeeds() {
    hunter.learn(AbilitySlot.FIRST, 3);
    killFromSpawner(3);

    assertThat(hunter.bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("3/20"));
  }

  @Test
  void tooFewKillsAtTheFirstLevelLeaveItInPlace() {
    hunter.learn(AbilitySlot.FIRST, 1);
    killFromSpawner(39);

    assertThat(spawnerDropped()).isFalse();
  }

  @Test
  void killsOfMobsFromNoSpawnerDoNotCount() {
    hunter.learn(AbilitySlot.FIRST, 3);
    for (int i = 0; i < 30; i++) {
      hunter.kill(hunter.zombie(4.5D, 4.5D));
    }

    assertThat(spawnerDropped()).isFalse();
  }

  @Test
  void spawnerMobsThatLeaveWithoutDyingFreeTheirPlace() {
    hunter.learn(AbilitySlot.FIRST, 3);
    SpawnerHunt hunt = hunter.bench.handler("hunter", "pickaxe", AbilitySlot.FIRST, SpawnerHunt.class);
    hunt.getConfig().maxTracked = 1;
    hunt.getConfig().killsByLevel = new int[]{1, 1, 1};
    HunterMob despawned = spawned();
    hunter.bench.adapt.post(new EntityRemoveEvent(despawned, EntityRemoveEvent.Cause.DESPAWN));

    hunter.kill(spawned());

    assertThat(spawnerDropped()).isTrue();
  }

  @Test
  void pastTheLimitTheNewestSpawnIsStillCounted() {
    hunter.learn(AbilitySlot.FIRST, 3);
    SpawnerHunt hunt = hunter.bench.handler("hunter", "pickaxe", AbilitySlot.FIRST, SpawnerHunt.class);
    hunt.getConfig().maxTracked = 1;
    hunt.getConfig().killsByLevel = new int[]{1, 1, 1};
    spawned();

    hunter.kill(spawned());

    assertThat(spawnerDropped()).isTrue();
  }

  private HunterMob spawned() {
    HunterMob zombie = hunter.zombie(4.5D, 4.5D);
    hunter.bench.adapt.post(new CreatureSpawnEvent(zombie, zombie.location(), CreatureSpawnEvent.Reason.SPAWNER));
    return zombie;
  }

  private void killFromSpawner(int kills) {
    for (int i = 0; i < kills; i++) {
      HunterMob zombie = hunter.zombie(4.5D, 4.5D);
      hunter.bench.adapt.post(new CreatureSpawnEvent(zombie, zombie.location(), CreatureSpawnEvent.Reason.SPAWNER));
      hunter.kill(zombie);
    }
  }

  private boolean spawnerDropped() {
    BlockRef block = hunter.bench.world.blockAt(SPAWNER);
    BlockDropItemEvent drop = hunter.bench.adapt.post(new BlockDropItemEvent(hunter.bench.player, block,
        FakeBlockState.of("spawner"), List.<ItemEntityRef>of(), Id.minecraft("zombie")));
    for (ItemEntityRef item : drop.items()) {
      if (item.item().type().equals(Id.minecraft("spawner"))) {
        return true;
      }
    }
    return hunter.count("spawner") > 0;
  }
}
