package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.InsightReads;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.adaptation.hunter.HunterSnareLine;
import art.arcane.adapt.content.adaptation.hunter.HunterSnares;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Hunter, second ability: Tripwire Instinct makes placed snares leap onto known creatures. */
class TripwireInstinctTest {
  private static final HunterSnares.Settings SETTINGS = new HunterSnares.Settings(1.6D, 6, 500L, 2400L, 4, 64, 8);
  private static final double SNARE_X = 10.5D;
  private static final double SNARE_Z = 0.5D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Clock clock;
  private TripwireInstinct tripwire;
  private StalkersTrail stalkers;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillHunter.class));
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aStudiedZombieWithinReachIsCaughtAndSpendsACharge() {
    learn(1);
    FakeLiving zombie = study(MutationKit.zombie(bench.world, SNARE_X + 2.5D, SignatureBench.Y, SNARE_Z));
    HunterSnares.Snare snare = snare();
    int charges = snare.charges();

    tick();

    assertThat(zombie.modifiers(Attributes.MOVEMENT_SPEED)).isNotEmpty();
    assertThat(snare.charges()).isEqualTo(charges - 1);
  }

  @Test
  void anUnstudiedUnreadMobIsLeftAlone() {
    learn(3);
    FakeLiving zombie = MutationKit.zombie(bench.world, SNARE_X + 2.5D, SignatureBench.Y, SNARE_Z);
    HunterSnares.Snare snare = snare();
    int charges = snare.charges();

    tick();

    assertThat(zombie.modifiers(Attributes.MOVEMENT_SPEED)).isEmpty();
    assertThat(snare.charges()).isEqualTo(charges);
  }

  @Test
  void aMobReadWithinTwentySecondsIsCaughtAndAStaleReadIsNot() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, SNARE_X + 2.5D, SignatureBench.Y, SNARE_Z);
    long now = clock.millis();
    InsightReads.observe(bench.player, zombie, now, 500L);
    InsightReads.observe(bench.player, zombie, now + 500L, 500L);
    clock.advance(21_000L);
    snare();

    tick();
    assertThat(zombie.modifiers(Attributes.MOVEMENT_SPEED)).isEmpty();

    InsightReads.forget(bench.player.uuid());
    InsightReads.observe(bench.player, zombie, clock.millis() - 500L, 500L);
    InsightReads.observe(bench.player, zombie, clock.millis(), 500L);
    tick();
    assertThat(zombie.modifiers(Attributes.MOVEMENT_SPEED)).isNotEmpty();
  }

  @Test
  void theReachGrowsWithLevel() {
    learn(1);
    FakeLiving zombie = study(MutationKit.zombie(bench.world, SNARE_X + 4.5D, SignatureBench.Y, SNARE_Z));
    snare();
    tick();
    assertThat(zombie.modifiers(Attributes.MOVEMENT_SPEED)).isEmpty();

    bench.kit.learn("discovery", "hunter", AbilitySlot.SECOND, 2);
    tick();
    assertThat(zombie.modifiers(Attributes.MOVEMENT_SPEED)).isNotEmpty();
    assertThat(tripwire.reach(3)).isEqualTo(7D);
    assertThat(tripwire.rootTicks(3)).isEqualTo(50);
  }

  @Test
  void aBossIsImmune() {
    learn(3);
    FakeLiving boss = study(MutationKit.zombie(bench.world, SNARE_X + 2.5D, SignatureBench.Y, SNARE_Z));
    boss.trait(EntityTrait.BOSS);
    snare();

    tick();

    assertThat(boss.modifiers(Attributes.MOVEMENT_SPEED)).isEmpty();
  }

  @Test
  void aTamedWolfIsNeverCaught() {
    learn(3);
    FakeLiving wolf = study(animal("wolf", SNARE_X + 2.5D));
    wolf.setTameOwner(bench.player.uuid());
    HunterSnares.Snare snare = snare();
    int charges = snare.charges();

    tick();

    assertThat(snare.charges()).isEqualTo(charges);
    assertThat(line().liveSnares(bench.player)).hasSize(1);
  }

  @Test
  void aPlayerIsNeverLeaptAt() {
    learn(3);
    FakePlayer other = bench.platform.player("Other", SNARE_X + 2.5D, SignatureBench.Y, SNARE_Z);
    HunterSnares.Snare snare = snare();
    int charges = snare.charges();

    tick();

    assertThat(snare.charges()).isEqualTo(charges);
    assertThat(other.modifiers(Attributes.MOVEMENT_SPEED)).isEmpty();
  }

  @Test
  void aStudiedAnimalIsCaughtForTheLead() {
    learn(3);
    study(animal("cow", SNARE_X + 3.5D));
    snare();

    tick();

    assertThat(line().liveSnares(bench.player)).isEmpty();
  }

  @Test
  void oneSnareLeapsOnceEveryThreeSeconds() {
    learn(3);
    FakeLiving first = study(MutationKit.zombie(bench.world, SNARE_X + 2.5D, SignatureBench.Y, SNARE_Z));
    HunterSnares.Snare snare = snare();
    tick();
    assertThat(first.modifiers(Attributes.MOVEMENT_SPEED)).isNotEmpty();
    first.remove();
    FakeLiving second = MutationKit.zombie(bench.world, SNARE_X - 2.5D, SignatureBench.Y, SNARE_Z);
    int charges = snare.charges();

    clock.advance(2_000L);
    tick();
    assertThat(second.modifiers(Attributes.MOVEMENT_SPEED)).isEmpty();
    assertThat(snare.charges()).isEqualTo(charges);

    clock.advance(1_100L);
    tick();
    assertThat(second.modifiers(Attributes.MOVEMENT_SPEED)).isNotEmpty();
    assertThat(snare.charges()).isEqualTo(charges - 1);
  }

  private void learn(int level) {
    bench.ability("discovery", "hunter", AbilitySlot.SECOND, level);
    tripwire = bench.handler("discovery", "hunter", AbilitySlot.SECOND, TripwireInstinct.class);
    stalkers = bench.upgrade("hunter", StalkersTrail.class, 1);
    bench.upgrade("discovery", ExplorersLuck.class, 3);
  }

  private FakeLiving study(FakeLiving creature) {
    SpeciesNotes.record(PlayerApi.profile(bench.profile), creature.type(), 1D, 10D);
    return creature;
  }

  private FakeLiving animal(String type, double x) {
    FakeLiving animal = new FakeLiving(Id.minecraft(type), new Loc(bench.world, x, SignatureBench.Y, SNARE_Z));
    animal.trait(EntityTrait.ANIMAL);
    return bench.world.add(animal);
  }

  private HunterSnares.Snare snare() {
    assertThat(stalkers.snares().place(bench.player, bench.world.blockAt((int) SNARE_X, SignatureBench.Y, (int) SNARE_Z),
        HunterSnares.Stamp.NONE, SETTINGS)).isTrue();
    return line().liveSnares(bench.player).getFirst();
  }

  private HunterSnareLine line() {
    return (HunterSnareLine) bench.registry.getAdaptation(HunterSnareLine.ID);
  }

  private void tick() {
    tripwire.onTick();
    bench.advance(2);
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
