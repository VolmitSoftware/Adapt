package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Brewing, third ability: Left Behind moves your harmful effects onto the creatures where you stood. */
class LeftBehindTest {
  private static final Id POISON = Id.minecraft("poison");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id LEVITATION = Id.minecraft("levitation");
  private static final Id SPEED = Id.minecraft("speed");

  @TempDir
  Path data;

  private SignatureBench bench;
  private Clock clock;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillBrewing.class));
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
    for (Id harmful : List.of(POISON, SLOWNESS, LEVITATION)) {
      bench.platform.host().effect(harmful, EffectCategory.HARMFUL, false);
    }
    bench.platform.host().effect(SPEED, EffectCategory.BENEFICIAL, false);
    RiftArrivalMoves.floor(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBlinkMovesTheEffectsOntoTheMobsWhereYouStoodAndCleansesYou() {
    learn(1);
    bench.player.addEffect(EffectInstance.of(POISON, 200, 1));
    bench.player.addEffect(EffectInstance.of(SLOWNESS, 100, 0));
    bench.player.addEffect(EffectInstance.of(SPEED, 600, 0));
    FakeLiving spider = RiftArrivalMoves.zombie(bench, 2.5D);

    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));

    assertThat(bench.player.hasEffect(POISON)).isFalse();
    assertThat(bench.player.hasEffect(SLOWNESS)).isFalse();
    assertThat(bench.player.hasEffect(SPEED)).as("helpful effects stay").isTrue();
    assertThat(spider.effect(POISON).amplifier()).isEqualTo(1);
    assertThat(spider.effect(POISON).durationTicks()).isEqualTo(200);
    assertThat(spider.effect(SLOWNESS).durationTicks()).isEqualTo(100);
  }

  @Test
  void aPearlLandingMovesThemToo() {
    learn(1);
    bench.player.addEffect(EffectInstance.of(POISON, 200, 0));
    FakeLiving zombie = RiftArrivalMoves.zombie(bench, 2.5D);

    RiftArrivalMoves.pearl(bench, RiftArrivalMoves.far(bench));

    assertThat(bench.player.hasEffect(POISON)).isFalse();
    assertThat(zombie.hasEffect(POISON)).isTrue();
  }

  @Test
  void theShareOfRemainingTimeGrowsWithTheLevel() {
    learn(3);
    bench.player.addEffect(EffectInstance.of(POISON, 200, 0));
    FakeLiving zombie = RiftArrivalMoves.zombie(bench, 2.5D);

    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));

    assertThat(zombie.effect(POISON).durationTicks()).isEqualTo(300);
  }

  @Test
  void radiusAndTargetCapScaleWithTheLevel() {
    learn(1);
    bench.player.addEffect(EffectInstance.of(POISON, 200, 0));
    FakeLiving[] near = new FakeLiving[4];
    for (int i = 0; i < near.length; i++) {
      near[i] = RiftArrivalMoves.zombie(bench, 1.5D + i * 0.5D);
    }
    FakeLiving beyond = RiftArrivalMoves.zombie(bench, 6.5D);

    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));

    long poisoned = java.util.Arrays.stream(near).filter((FakeLiving z) -> z.hasEffect(POISON)).count();
    assertThat(poisoned).as("three targets at level 1").isEqualTo(3L);
    assertThat(beyond.hasEffect(POISON)).isFalse();
  }

  @Test
  void anEmptyDepartureStillCleansesAndLevitationStays() {
    learn(1);
    bench.player.addEffect(EffectInstance.of(POISON, 200, 0));
    bench.player.addEffect(EffectInstance.of(LEVITATION, 200, 0));

    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));

    assertThat(bench.player.hasEffect(POISON)).isFalse();
    assertThat(bench.player.hasEffect(LEVITATION)).isTrue();
  }

  @Test
  void passiveAnimalsAndPlayersWhereFightsAreRefusedTakeNothing() {
    learn(1);
    bench.player.addEffect(EffectInstance.of(POISON, 200, 0));
    FakeLiving cow = new FakeLiving(Id.minecraft("cow"), new Loc(bench.world, 2.5D, SignatureBench.Y, 0.5D));
    cow.trait(EntityTrait.ANIMAL);
    bench.world.add(cow);
    FakePlayer other = bench.platform.player("Other", 0.5D, SignatureBench.Y, 2.5D);

    try (ClaimPast ignored = ClaimPast.open(-5D, ProtectionCheck.PVP)) {
      RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));
    }

    assertThat(cow.hasEffect(POISON)).isFalse();
    assertThat(other.hasEffect(POISON)).isFalse();
    assertThat(bench.player.hasEffect(POISON)).as("still cleansed").isFalse();
  }

  @Test
  void aPlayerYouMayFightTakesTheEffects() {
    learn(1);
    bench.player.addEffect(EffectInstance.of(POISON, 200, 0));
    FakePlayer foe = bench.platform.player("Foe", 0.5D, SignatureBench.Y, 2.5D);

    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));

    assertThat(foe.hasEffect(POISON)).isTrue();
  }

  @Test
  void theCooldownHoldsTheSecondBlinkAndShrinksWithTheLevel() {
    learn(1);
    LeftBehind behind = bench.handler("rift", "brewing", AbilitySlot.THIRD, LeftBehind.class);
    bench.player.addEffect(EffectInstance.of(POISON, 200, 0));
    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));
    assertThat(bench.ready(behind)).isFalse();

    bench.player.addEffect(EffectInstance.of(POISON, 200, 0));
    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench).add(-10D, 0D, 0D));
    assertThat(bench.player.hasEffect(POISON)).as("second blink inside the cooldown").isTrue();

    assertThat(behind.cooldownMillis(1)).isEqualTo(20_000L);
    assertThat(behind.cooldownMillis(2)).isEqualTo(15_000L);
    assertThat(behind.cooldownMillis(3)).isEqualTo(10_000L);
  }

  @Test
  void aPlayerWithoutTheMutationKeepsTheirEffects() {
    bench.kit.mutate("rift", "brewing");
    bench.player.addEffect(EffectInstance.of(POISON, 200, 0));

    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));

    assertThat(bench.player.hasEffect(POISON)).isTrue();
  }

  private void learn(int level) {
    bench.ability("rift", "brewing", AbilitySlot.THIRD, level);
    assertThat(bench.handler("rift", "brewing", AbilitySlot.THIRD, LeftBehind.class)).isNotNull();
  }

  private static final class Clock implements AdaptClock {
    private long millis;

    private Clock(long millis) {
      this.millis = millis;
    }

    void advance(long by) {
      millis += by;
    }

    @Override
    public long millis() {
      return millis;
    }

    @Override
    public long tick() {
      return millis / 50L;
    }
  }
}
