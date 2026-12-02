package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Rift, second ability: Pearl Stasis stops your pearls in flight on a press. */
class PearlStasisTest {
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

  private static final Vec3 FLIGHT = new Vec3(1D, 0.2D, 0D);

  @Test
  void swappingHandsStopsEveryPearlYouHaveInFlight() {
    learn(1);
    FakeProjectile near = pearl(3.5D);
    FakeProjectile far = pearl(30.5D);

    PlayerSwapHandItemsEvent swap = swap(false);

    assertThat(swap.isCancelled()).isTrue();
    assertThat(near.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(far.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(near.hasGravity()).isFalse();
  }

  @Test
  void theFirstLevelLetsThePearlsFlyOnAfterSixSeconds() {
    learn(1);
    FakeProjectile pearl = pearl(3.5D);
    swap(false);

    bench.advance(119);
    Vec3 stillHeld = pearl.velocity();
    bench.advance(2);

    assertThat(stillHeld).isEqualTo(Vec3.ZERO);
    assertThat(pearl.velocity()).isEqualTo(FLIGHT);
    assertThat(pearl.hasGravity()).isTrue();
  }

  @Test
  void aSecondPressLetsThemGoEarly() {
    learn(3);
    FakeProjectile pearl = pearl(3.5D);
    swap(false);
    bench.advance(5);

    swap(false);

    assertThat(pearl.velocity()).isEqualTo(FLIGHT);
  }

  @Test
  void aSneakingSwapIsLeftToTheChronosTrigger() {
    learn(3);
    FakeProjectile pearl = pearl(3.5D);

    PlayerSwapHandItemsEvent swap = swap(true);

    assertThat(swap.isCancelled()).isFalse();
    assertThat(pearl.velocity()).isEqualTo(FLIGHT);
  }

  @Test
  void withNoPearlOutSwappingHandsStaysASwap() {
    learn(3);

    assertThat(swap(false).isCancelled()).isFalse();
  }

  @Test
  void anUnlearnedPlayerCannotStopPearls() {
    learn(0);
    FakeProjectile pearl = pearl(3.5D);

    PlayerSwapHandItemsEvent swap = swap(false);

    assertThat(swap.isCancelled()).isFalse();

    assertThat(pearl.velocity()).isEqualTo(FLIGHT);
  }

  private void learn(int level) {
    if (level > 0) {
      bench.ability("chronos", "rift", AbilitySlot.SECOND, level);
    }
    bench.handler("chronos", "rift", AbilitySlot.SECOND, PearlStasis.class);
  }

  private PlayerSwapHandItemsEvent swap(boolean sneaking) {
    bench.player.setSneaking(sneaking);
    PlayerSwapHandItemsEvent swap = bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player,
        bench.player.inventory().mainHand(), bench.player.inventory().offHand()));
    bench.player.setSneaking(false);
    return swap;
  }

  private FakeProjectile pearl(double x) {
    FakeProjectile pearl = new FakeProjectile(Id.minecraft("ender_pearl"), new Loc(bench.world, x, 62D, 0.5D));
    pearl.setShooter(bench.player);
    pearl.setVelocity(FLIGHT);
    bench.world.add(pearl);
    bench.adapt.post(new ProjectileLaunchEvent(pearl));
    return pearl;
  }
}
