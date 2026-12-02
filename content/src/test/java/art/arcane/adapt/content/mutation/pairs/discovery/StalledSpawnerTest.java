package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.ChronosInstantRecall;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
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

/** Discovery leading Chronos, third ability: Stalled Spawner stops a spawner you click with a clock. */
class StalledSpawnerTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillChronos.class));
    bench.world.set(new BlockPos(0, SignatureBench.Y + 1, 4), FakeBlockState.of("spawner"));
    bench.player.holding(new FakeItem(Id.minecraft("clock"), 1));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aClickedSpawnerStopsSpawning() {
    bench.ability("discovery", "chronos", AbilitySlot.THIRD, 1);

    DiscoveryBench.use(bench);

    assertThat(spawn(1.5D, 5.5D).isCancelled()).isTrue();
  }

  @Test
  void spawnsFarFromTheSpawnerGoOn() {
    bench.ability("discovery", "chronos", AbilitySlot.THIRD, 3);

    DiscoveryBench.use(bench);

    assertThat(spawn(30.5D, 30.5D).isCancelled()).isFalse();
  }

  @Test
  void withoutTheClickTheSpawnerKeepsSpawning() {
    bench.ability("discovery", "chronos", AbilitySlot.THIRD, 3);

    assertThat(spawn(1.5D, 5.5D).isCancelled()).isFalse();
  }

  @Test
  void atASpawnerFirstSightYieldsAndKeepsItsMark() {
    bench.ability("discovery", "chronos", AbilitySlot.FIRST, 1);
    bench.kit.learn("discovery", "chronos", AbilitySlot.THIRD, 1);
    bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 0), FakeBlockState.of("stone"));
    bench.player.setOnGround(true);
    FirstSightMark mark = bench.handler("discovery", "chronos", AbilitySlot.FIRST, FirstSightMark.class);
    DiscoveryBench.seeded(bench, "first-sight-mark");
    mark.onTick();
    bench.advance(2);
    bench.player.moveTo(new Loc(bench.world, 40.5D, SignatureBench.Y, 0.5D));
    bench.world.set(new BlockPos(40, SignatureBench.Y + 1, 4), FakeBlockState.of("spawner"));

    DiscoveryBench.use(bench);

    assertThat(spawn(41.5D, 5.5D).isCancelled()).isTrue();
    assertThat(bench.player.location().blockX()).isEqualTo(40);
    bench.world.set(new BlockPos(40, SignatureBench.Y + 1, 4), FakeBlockState.of("air"));
    DiscoveryBench.use(bench);
    assertThat(bench.player.location().blockX()).isZero();
  }

  /** Mutating Chronos retires Instant Recall for its learners, and a spawner click on cooldown stays denied anyway. */
  @Test
  void aSpawnerClickOnCooldownIsNotARecall() {
    bench.ability("discovery", "chronos", AbilitySlot.THIRD, 1);
    ChronosInstantRecall recall = bench.registry.getSkill("chronos").getAdaptations().stream()
        .filter(ChronosInstantRecall.class::isInstance).map(ChronosInstantRecall.class::cast).findFirst().orElseThrow();
    bench.profile.getData().getSkillLine("chronos").setAdaptation(recall, 1);
    DiscoveryBench.use(bench);
    int heard = bench.player.heardSounds().size();

    PlayerInteractEvent refused = DiscoveryBench.use(bench);

    assertThat(refused.useItem()).isEqualTo(UseResult.DENY);
    assertThat(bench.player.heardSounds().subList(heard, bench.player.heardSounds().size()))
        .doesNotContain(Sounds.ENTITY_ITEM_FRAME_ROTATE_ITEM);
    assertThat(bench.player.inventory().mainHand().amount()).isEqualTo(1);
    bench.world.set(new BlockPos(0, SignatureBench.Y + 1, 4), FakeBlockState.of("air"));
    assertThat(DiscoveryBench.use(bench).useItem()).isEqualTo(UseResult.DEFAULT);
    assertThat(bench.player.heardSounds()).doesNotContain(Sounds.ENTITY_ITEM_FRAME_ROTATE_ITEM);
  }

  private CreatureSpawnEvent spawn(double x, double z) {
    DiscoveryMob zombie = DiscoveryMob.zombie(bench, x, z);
    return bench.adapt.post(new CreatureSpawnEvent(zombie, new Loc(bench.world, x, SignatureBench.Y, z),
        CreatureSpawnEvent.Reason.SPAWNER));
  }
}
