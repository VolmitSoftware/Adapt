package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.adaptation.discovery.upgraded.Omniscience;
import art.arcane.adapt.content.adaptation.tragoul.PairLanceChain;
import art.arcane.adapt.content.adaptation.tragoul.TragoulLance;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** TragOul leading Discovery, second ability: Studied Lance throws every kill's lance at the creature Omniscience read. */
class StudiedLanceTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private MockedStatic<Mutations> parents;
  private FakeLiving near;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillDiscovery.class));
    parents = LanceTestKit.parents(Map.of(TragoulLance.ID, 1, Omniscience.ID, 1));
    near = MutationKit.zombie(bench.world, 5.5D, SignatureBench.Y, 0.5D);
    bench.upgrade("discovery", Omniscience.class, 1);
  }

  @AfterEach
  void stop() {
    parents.close();
    bench.close();
  }

  private StudiedLance learn(int level) {
    bench.ability("tragoul", "discovery", AbilitySlot.SECOND, level);
    StudiedLance lance = bench.handler("tragoul", "discovery", AbilitySlot.SECOND, StudiedLance.class);
    assertThat(lance).isNotNull();
    return lance;
  }

  private FakeLiving study(double z) {
    FakeLiving studied = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, z);
    studied.setAttributeBase(Attributes.MAX_HEALTH, 100D);
    studied.setHealth(100D);
    bench.platform.host().track(studied);
    read(studied);
    return studied;
  }

  /** Tells the readers of Omniscience's readout that the bench player is looking at {@code creature}. */
  @SuppressWarnings("unchecked")
  private void read(LivingRef creature) {
    try {
      Field field = Omniscience.class.getDeclaredField("READS");
      field.setAccessible(true);
      for (BiConsumer<PlayerRef, LivingRef> reader : (List<BiConsumer<PlayerRef, LivingRef>>) field.get(null)) {
        reader.accept(bench.player, creature);
      }
    } catch (ReflectiveOperationException failure) {
      throw new AssertionError(failure);
    }
  }

  private FakeLiving corpse() {
    return MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
  }

  @Test
  void theLanceGoesForTheStudiedCreatureOverTheNearestOne() {
    learn(1);
    FakeLiving studied = study(13.5D);

    LanceTestKit.kill(bench, corpse(), 2D);

    assertThat(studied.damageTaken()).isPositive();
    assertThat(near.damageTaken()).isZero();
  }

  @Test
  void turningBackToFinishTheCorpseKeepsThePreviousStudyAndItsExposure() {
    learn(3);
    FakeLiving marked = study(21.5D);
    FakeLiving victim = corpse();
    bench.platform.host().track(victim);
    read(victim);
    read(victim);
    LanceTestKit.kill(bench, victim, 2D);

    assertThat(marked.damageTaken()).isPositive();
    assertThat(near.damageTaken()).isZero();
    assertThat(strike(marked, 10D).damage()).isCloseTo(plain() * 1.4D, within(1.0E-9D));
  }

  @Test
  void lookingAtTheVictimDoesNotRefreshThePreviousCreaturesMemory() {
    StudiedLance lance = learn(3);
    lance.getConfig().memoryMillis = 100L;
    AdaptClock clock = mock(AdaptClock.class);
    long now = System.currentTimeMillis();
    when(clock.millis()).thenReturn(now);
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
    FakeLiving marked = study(21.5D);
    when(clock.millis()).thenReturn(now + 200L);
    FakeLiving victim = corpse();
    read(victim);
    LanceTestKit.kill(bench, victim, 2D);

    assertThat(marked.damageTaken()).isZero();
    assertThat(near.damageTaken()).isPositive();
  }

  @Test
  void aStudiedCreatureOutOfReachIsPassedOver() {
    learn(1);
    FakeLiving studied = study(20.5D);

    LanceTestKit.kill(bench, corpse(), 2D);

    assertThat(studied.damageTaken()).isZero();
    assertThat(near.damageTaken()).isPositive();
  }

  @Test
  void theTopLevelReachesTwentyFourBlocks() {
    learn(3);
    FakeLiving studied = study(23.5D);

    LanceTestKit.kill(bench, corpse(), 2D);

    assertThat(studied.damageTaken()).isPositive();
  }

  @Test
  void everyKillThrowsALanceWithNoWaitBetween() {
    learn(1);
    FakeLiving studied = study(13.5D);

    LanceTestKit.kill(bench, corpse(), 2D);
    double first = studied.damageTaken();
    LanceTestKit.kill(bench, corpse(), 2D);

    assertThat(first).isPositive();
    assertThat(studied.damageTaken()).isGreaterThan(first);
  }

  @Test
  void aStudiedCreatureTheLanceHitsIsExposedAndTakesMoreFromYou() {
    learn(1);
    FakeLiving studied = study(13.5D);

    LanceTestKit.kill(bench, corpse(), 2D);

    assertThat(strike(studied, 10D).damage()).isCloseTo(plain() * 1.2D, within(1.0E-9D));
  }

  @Test
  void theExposedBonusGrowsWithTheLevelAndEndsAfterSixSeconds() {
    learn(3);
    FakeLiving studied = study(13.5D);
    LanceTestKit.kill(bench, corpse(), 2D);

    assertThat(strike(studied, 10D).damage()).isCloseTo(plain() * 1.4D, within(1.0E-9D));
    // LanceTestKit.kill already advanced one tick past impact.
    bench.advance(118);
    assertThat(strike(studied, 10D).damage()).isCloseTo(plain() * 1.4D, within(1.0E-9D));
    bench.advance(1);
    assertThat(strike(studied, 10D).damage()).isCloseTo(plain(), within(1.0E-9D));
  }

  @Test
  void aCreatureThatWasNotStudiedIsNotExposed() {
    learn(1);

    LanceTestKit.kill(bench, corpse(), 2D);

    assertThat(near.damageTaken()).isPositive();
    assertThat(strike(near, 10D).damage()).isCloseTo(plain(), within(1.0E-9D));
  }

  @Test
  void aKillAtTheTopOfTheChainThrowsNothing() {
    learn(1);
    FakeLiving studied = study(13.5D);
    FakeLiving last = corpse();
    PairLanceChain.stamp(last, PairLanceChain.MAX_GENERATION);

    LanceTestKit.kill(bench, last, 2D);

    assertThat(studied.damageTaken()).isZero();
    assertThat(near.damageTaken()).isZero();
  }

  @Test
  void aKillOneStepIntoTheChainStillThrows() {
    learn(1);
    FakeLiving studied = study(13.5D);
    FakeLiving second = corpse();
    PairLanceChain.stamp(second, PairLanceChain.MAX_GENERATION - 1);

    LanceTestKit.kill(bench, second, 2D);

    assertThat(studied.damageTaken()).isPositive();
  }

  /** What a 10 point hit on a creature that is not exposed comes to, with the bench player's attack charge. */
  private double plain() {
    double hit = strike(MutationKit.zombie(bench.world, 7.5D, SignatureBench.Y, 7.5D), 10D).damage();
    assertThat(hit).as("a fully charged strike on one unmarked creature").isEqualTo(10D);
    return hit;
  }

  private EntityDamageByEntityEvent strike(FakeLiving victim, double damage) {
    // Keep the struck creature alone. Globe would split this hit among the others near the lance.
    Loc original = victim.location();
    Loc here = bench.player.location();
    Loc clearing = here.add(48D, 0D, 0D);
    bench.player.moveTo(clearing);
    victim.moveTo(clearing.add(0D, 0D, 2D));
    bench.player.attackStrength(1F, true);
    victim.setNoDamageTicks(0);
    victim.setLastHurtAmount(0D);
    try {
      return bench.adapt.post(new EntityDamageByEntityEvent(victim, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
          Id.minecraft("player_attack"), damage, false, FinalDamage.IDENTITY));
    } finally {
      victim.moveTo(original);
      bench.player.moveTo(here);
    }
  }
}
