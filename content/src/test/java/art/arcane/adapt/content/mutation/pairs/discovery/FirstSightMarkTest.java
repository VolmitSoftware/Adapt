package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillDiscovery;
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

/** Discovery leading Chronos, first ability: First Sight Mark returns you to a first visit's spot. */
class FirstSightMarkTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillChronos.class));
    bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 0), FakeBlockState.of("stone"));
    bench.player.setOnGround(true);
    bench.player.holding(new FakeItem(Id.minecraft("clock"), 1));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aClockClickReturnsYouToTheMarkedSpot() {
    mark(1);
    bench.player.moveTo(new Loc(bench.world, 60.5D, SignatureBench.Y, 0.5D));

    PlayerInteractEvent click = DiscoveryBench.use(bench);

    assertThat(bench.player.location().blockX()).isZero();
    assertThat(click.useItem()).isEqualTo(UseResult.DENY);
  }

  @Test
  void theFirstLevelCannotReturnFromTooFar() {
    mark(1);
    bench.player.moveTo(new Loc(bench.world, 300.5D, SignatureBench.Y, 0.5D));

    DiscoveryBench.use(bench);

    assertThat(bench.player.location().blockX()).isEqualTo(300);
  }

  @Test
  void theTopLevelReturnsFromFarther() {
    mark(3);
    bench.player.moveTo(new Loc(bench.world, 300.5D, SignatureBench.Y, 0.5D));

    DiscoveryBench.use(bench);

    assertThat(bench.player.location().blockX()).isZero();
  }

  @Test
  void aSneakingClockClickIsLeftToTheChronosClockAbilities() {
    mark(3);
    bench.player.moveTo(new Loc(bench.world, 60.5D, SignatureBench.Y, 0.5D));
    bench.player.setSneaking(true);

    DiscoveryBench.use(bench);

    assertThat(bench.player.location().blockX()).isEqualTo(60);
  }

  @Test
  void aRefusedReturnLeavesTheClickOpen() {
    mark(1);
    bench.player.moveTo(new Loc(bench.world, 300.5D, SignatureBench.Y, 0.5D));

    PlayerInteractEvent click = DiscoveryBench.use(bench);

    assertThat(click.useItem()).isEqualTo(UseResult.DEFAULT);
    assertThat(bench.player.location().blockX()).isEqualTo(300);
  }

  private void mark(int level) {
    bench.ability("discovery", "chronos", AbilitySlot.FIRST, level);
    FirstSightMark mark = bench.handler("discovery", "chronos", AbilitySlot.FIRST, FirstSightMark.class);
    DiscoveryBench.seeded(bench, "first-sight-mark");
    mark.onTick();
    bench.advance(2);
  }
}
