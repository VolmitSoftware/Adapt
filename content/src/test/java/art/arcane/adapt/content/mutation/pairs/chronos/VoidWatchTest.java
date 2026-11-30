package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Rift, third ability: Void Watch blinks you out of the void. */
class VoidWatchTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillRift.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void fallingIntoTheVoidWhileSneakingBlinksYouBack() {
    bench.ability("chronos", "rift", AbilitySlot.THIRD, 1);
    WatchBench.learnPocketWatch(bench);
    standOnStone();
    bench.player.setSneaking(true);

    fallTo(-80D);
    bench.advance(1);

    assertThat(bench.player.location().y()).isEqualTo(SignatureBench.Y);
  }

  @Test
  void withoutSneakingYouKeepFalling() {
    bench.ability("chronos", "rift", AbilitySlot.THIRD, 3);
    WatchBench.learnPocketWatch(bench);
    standOnStone();

    fallTo(-80D);
    bench.advance(1);

    assertThat(bench.player.location().y()).isEqualTo(-80D);
  }

  private void standOnStone() {
    bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 0), FakeBlockState.of("stone"));
    bench.player.setOnGround(true);
    Loc here = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, here, here));
  }

  private void fallTo(double y) {
    Loc from = bench.player.location();
    Loc to = new Loc(bench.world, 0.5D, y, 0.5D);
    bench.player.setOnGround(false);
    bench.player.moveTo(to);
    bench.adapt.post(new PlayerMoveEvent(bench.player, from, to));
  }
}
