package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.MutationPrice;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.engine.mutation.engine.MutationAdaptation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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
  void aPearlRescuesAnUnexpectedFallWithoutSneaking() {
    watchWithPearls();
    fallTo(-80D);
    bench.advance(1);
    assertThat(bench.player.location().y()).isEqualTo(SignatureBench.Y);
    assertThat(bench.player.inventory().contains(Id.minecraft("ender_pearl"), 2)).isFalse();
    assertThat(bench.player.inventory().contains(Id.minecraft("ender_pearl"), 1)).isTrue();
  }

  @Test
  void lavaRecallsToSolidGroundAndExtinguishesThePlayer() {
    watchWithPearls();
    bench.world.set(new BlockPos(0, SignatureBench.Y - 3, 0), FakeBlockState.of("lava"));
    bench.player.setFireTicks(80);
    fallTo(SignatureBench.Y - 3);
    bench.advance(1);
    assertThat(bench.player.location().y()).isEqualTo(SignatureBench.Y);
    assertThat(bench.player.fireTicks()).isZero();
  }

  @Test
  void losingTheLedgeKeepsThePearl() {
    watchWithPearls();
    bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 0), FakeBlockState.of("air"));
    fallTo(-80D);
    bench.advance(1);
    assertThat(bench.player.location().y()).isEqualTo(-80D);
    assertThat(bench.player.inventory().contains(Id.minecraft("ender_pearl"), 2)).isTrue();
  }

  @Test
  void fireResistanceKeepsLavaSwimsVoluntary() {
    watchWithPearls();
    bench.player.addEffect(EffectInstance.of(Id.minecraft("fire_resistance"), 80, 0));
    bench.world.set(new BlockPos(0, SignatureBench.Y - 3, 0), FakeBlockState.of("lava"));
    fallTo(SignatureBench.Y - 3);
    bench.advance(1);
    assertThat(bench.player.location().y()).isEqualTo(SignatureBench.Y - 3);
    assertThat(bench.player.inventory().contains(Id.minecraft("ender_pearl"), 2)).isTrue();
  }

  private void watchWithPearls() {
    bench.ability("chronos", "rift", AbilitySlot.THIRD, 1);
    WatchBench.learnPocketWatch(bench);
    bench.player.holding(new FakeItem(Id.minecraft("ender_pearl"), 2));
    standOnStone();
  }

  @Test
  void itIsOneCheapLevelWithAShortCooldown() {
    MutationAdaptation ability = bench.ability("chronos", "rift", AbilitySlot.THIRD, 1);

    assertThat(ability.getSignature().price()).isEqualTo(VoidWatch.PRICE);
    assertThat(ability.getMaxLevel()).isEqualTo(1);
    assertThat(ability.getSignature().getMaxLevel()).isEqualTo(1);
    assertThat(ability.getCostFor(1)).isEqualTo(4).isLessThan(MutationPrice.ABILITY.costFor(1));
    assertThat(ability.getCooldownMillis(1)).isEqualTo(15_000L);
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
    bench.ability("chronos", "rift", AbilitySlot.THIRD, 1);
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
