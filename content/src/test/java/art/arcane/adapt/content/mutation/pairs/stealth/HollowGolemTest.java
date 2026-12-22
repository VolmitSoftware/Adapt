package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Golemancy, first ability: Hollow Golem hides you inside your own golem and steps you out behind its target. */
class HollowGolemTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private HollowGolem hollow;
  private Clock clock;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillGolemancy.class));
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
    StealthPairMob.floor(bench.world);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("stealth", "golemancy", AbilitySlot.FIRST, level);
    hollow = bench.handler("stealth", "golemancy", AbilitySlot.FIRST, HollowGolem.class);
    assertThat(hollow).isNotNull();
    bench.player.setSneaking(true);
  }

  private void click(GolemHandle golem) {
    bench.adapt.post(new PlayerInteractEntityEvent(bench.player, golem.entity(), Hand.MAIN_HAND, null));
  }

  private void sneakAgain() {
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
  }

  private void pass(long millis) {
    clock.advance(millis);
    hollow.onTick();
  }

  private void stepOut() {
    sneakAgain();
    bench.advance(10);
  }

  private static EntityDamageEvent hurt(GolemHandle golem, double amount) {
    return new EntityDamageEvent(golem.entity(), DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), amount,
        FinalDamage.IDENTITY);
  }

  @Test
  void sneakingOnYourOwnGolemWithAnEmptyHandPutsYouInsideItHiddenFromMobs() {
    learn(1);
    try (PairGolems golems = new PairGolems(bench)) {
      GolemHandle golem = golems.golem(3D);

      click(golem);

      assertThat(hollow.riding(bench.player.uuid())).isTrue();
      assertThat(golem.entity().passengers()).contains(bench.player);
      assertThat(PairTests.veiled(bench)).isTrue();
      assertThat(PairTests.refused(bench, 6D)).as("mobs cannot take you as a target").isTrue();
    }
  }

  @Test
  void theRideLastsAtMostEightTenOrTwelveSeconds() {
    long[] expected = {8_000L, 10_000L, 12_000L};
    for (int level = 1; level <= 3; level++) {
      learn(level);
      try (PairGolems golems = new PairGolems(bench)) {
        GolemHandle golem = golems.golem(3D);
        click(golem);
        pass(expected[level - 1] - 500L);
        assertThat(hollow.riding(bench.player.uuid())).as("level " + level + " still inside").isTrue();
        pass(600L);
        bench.advance(10);
        assertThat(hollow.riding(bench.player.uuid())).as("level " + level + " out").isFalse();
      }
      bench.close();
      start();
    }
  }

  @Test
  void theRiderTakesHalfOfTheDamageTheGolemTakes() {
    learn(1);
    try (PairGolems golems = new PairGolems(bench)) {
      GolemHandle golem = golems.golem(3D);
      click(golem);
      double before = bench.player.health();

      bench.adapt.post(hurt(golem, 6D));

      assertThat(before - bench.player.health()).isEqualTo(3D);
    }
  }

  @Test
  void steppingOutPutsYouBehindTheGolemsTargetWithADeathMarkOpening() {
    learn(1);
    bench.upgrade("stealth", DeathMark.class, 1);
    try (PairGolems golems = new PairGolems(bench)) {
      GolemHandle golem = golems.golem(3D);
      StealthPairMob victim = StealthPairMob.at(bench.world, 5.5D, SignatureBench.Y, 0.5D);
      victim.setHealth(20D);
      victim.moveTo(victim.location().withRotation(90F, 0F));
      ((StealthPairMob) golem.entity()).setTarget(victim);
      click(golem);

      stepOut();

      assertThat(hollow.riding(bench.player.uuid())).isFalse();
      assertThat(golem.entity().passengers()).doesNotContain(bench.player);
      assertThat(bench.player.location().x()).as("behind a mob that faces west... east is its back").isGreaterThan(victim.location().x());
      assertThat(bench.kit.hit(bench.player, victim, 4D, false).damage()).as("the opening makes the hit an execution").isEqualTo(20D);
    }
  }

  @Test
  void theGolemPullsEveryMobWithinEightBlocksOntoItselfAfterTheStepOut() {
    learn(1);
    try (PairGolems golems = new PairGolems(bench)) {
      GolemHandle golem = golems.golem(3D);
      StealthPairMob near = StealthPairMob.at(bench.world, 7D, SignatureBench.Y, 0.5D);
      StealthPairMob far = StealthPairMob.at(bench.world, 3D + 12D, SignatureBench.Y, 0.5D);
      near.setTarget(bench.player);
      click(golem);

      stepOut();
      bench.advance(2);

      assertThat(near.target()).isSameAs(golem.entity());
      assertThat(far.target()).isNull();
    }
  }

  @Test
  void aGolemOfSomeoneElseCannotBeRidden() {
    learn(1);
    try (PairGolems golems = new PairGolems(bench)) {
      GolemHandle foreign = golems.golem(3D, UUID.randomUUID());

      click(foreign);

      assertThat(hollow.riding(bench.player.uuid())).isFalse();
      assertThat(foreign.entity().passengers()).isEmpty();
    }
  }

  @Test
  void aFullHandOrNoSneakDoesNotRide() {
    learn(1);
    try (PairGolems golems = new PairGolems(bench)) {
      GolemHandle golem = golems.golem(3D);
      bench.player.setSneaking(false);

      click(golem);

      assertThat(hollow.riding(bench.player.uuid())).isFalse();
    }
  }

  @Test
  void theCooldownRunsThirtySecondsFromEntry() {
    learn(1);
    try (PairGolems golems = new PairGolems(bench)) {
      click(golems.golem(3D));

      assertThat(hollow.cooldownMillis(1)).isEqualTo(30_000L);
      assertThat(hollow.cooldownMillis(3)).isEqualTo(30_000L);
      assertThat(bench.ready(hollow)).isFalse();
    }
  }

  @Test
  void aDestroyedGolemThrowsYouOutAtOnce() {
    learn(1);
    try (PairGolems golems = new PairGolems(bench)) {
      GolemHandle golem = golems.golem(3D);
      click(golem);
      golem.entity().setHealth(0D);

      BridgedPost.post(bench.adapt.bus(), () -> new EntityDeathEvent(golem.entity(), null, null, null,
          DamageCause.ENTITY_ATTACK, List.of(), 0));

      assertThat(hollow.riding(bench.player.uuid())).isFalse();
      assertThat(PairTests.veiled(bench)).as("the exit veil").isTrue();
    }
  }

  @Test
  void loggingOutEndsTheRideWithoutExitEffects() {
    learn(1);
    try (PairGolems golems = new PairGolems(bench)) {
      GolemHandle golem = golems.golem(3D);
      click(golem);

      bench.adapt.post(new PlayerQuitEvent(bench.player));

      assertThat(hollow.riding(bench.player.uuid())).isFalse();
      assertThat(golem.entity().passengers()).isEmpty();
    }
  }

  @Test
  void theIronCreakWarnsHalfASecondBeforeYouStepOut() {
    learn(1);
    List<AdaptEffectEvent> cues = StealthCueLog.cues(bench, "hollow_golem");
    try (PairGolems golems = new PairGolems(bench)) {
      GolemHandle golem = golems.golem(3D);
      click(golem);
      sneakAgain();

      assertThat(hollow.riding(bench.player.uuid())).as("still inside while it creaks").isTrue();
      bench.advance(10);
      assertThat(hollow.riding(bench.player.uuid())).isFalse();
      assertThat(cues).hasSize(3);
    }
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
