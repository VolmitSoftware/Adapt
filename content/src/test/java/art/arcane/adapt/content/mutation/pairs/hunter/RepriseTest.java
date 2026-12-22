package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.ChronosHourglassGuard;
import art.arcane.adapt.content.adaptation.chronos.upgraded.SecondChance;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Hunter leading Chronos, second ability: Reprise winds Second Chance back on cap kills and lands every rewind in a frenzy. */
class RepriseTest {
  private static final int LANDING_TICKS = 5;
  private static final long SLACK = 500L;

  @TempDir
  Path data;

  private HunterBench hunter;
  private ApexPredator apex;
  private BloodFrenzy frenzy;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "chronos", SkillChronos.class);
    hunter.mutateOnly();
    hunter.bench.player.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    hunter.bench.player.setHealth(20D);
    apex = hunter.bench.upgrade("hunter", ApexPredator.class, 3);
    frenzy = hunter.bench.upgrade("hunter", BloodFrenzy.class, 1);
    hunter.bench.upgrade("chronos", SecondChance.class, 1);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aCapKillTakesTenSecondsOffTheRecharge() {
    hunter.relearn(AbilitySlot.SECOND, 1);
    rewind();
    long before = remaining();

    capKill(hunter.zombie(0.5D, 2.5D));

    assertThat(before - remaining()).isCloseTo(10_000L, within(SLACK));
  }

  @Test
  void bigGameAtTheTopLevelTakesFortySeconds() {
    hunter.relearn(AbilitySlot.SECOND, 3);
    rewind();
    long before = remaining();

    capKill(hunter.mob("ravager", 0.5D, 2.5D, EntityTrait.MONSTER));

    assertThat(before - remaining()).isCloseTo(40_000L, within(SLACK));
  }

  @Test
  void killsBelowCapByPlayersOrFarmedTakeNothing() {
    hunter.relearn(AbilitySlot.SECOND, 3);
    rewind();
    long before = remaining();

    HunterMob uncapped = hunter.zombie(0.5D, 2.5D);
    apex.ramps.set(hunter.bench.player.uuid(), uncapped.uuid(), cap() - 1, System.currentTimeMillis());
    hunter.kill(uncapped);
    assertThat(before - remaining()).as("below the ramp cap").isLessThan(SLACK);
    HunterMob spawned = hunter.zombie(1.5D, 2.5D);
    hunter.bench.adapt.post(new CreatureSpawnEvent(spawned, spawned.location(), CreatureSpawnEvent.Reason.SPAWNER));
    capKill(spawned);
    assertThat(before - remaining()).as("spawner mob").isLessThan(SLACK);
    HunterMob fallen = hunter.zombie(2.5D, 2.5D);
    hunter.bench.adapt.post(new EntityDamageEvent(fallen, DamageCause.FALL, Id.minecraft("fall"), 2D, FinalDamage.IDENTITY));
    capKill(fallen);
    assertThat(before - remaining()).as("fall damage in the farm window").isLessThan(SLACK);
    FakePlayer rival = hunter.bench.world.add(new FakePlayer("Rival", new Loc(hunter.bench.world, 3.5D,
        SignatureBench.Y, 2.5D)));
    capKill(rival);

    assertThat(before - remaining()).isLessThan(SLACK);
  }

  @Test
  void aManualRewindComesBackNoSoonerThanFortyFiveSeconds() {
    hunter.relearn(AbilitySlot.SECOND, 3);
    rewind();

    for (int kill = 0; kill < 12; kill++) {
      capKill(hunter.zombie(0.5D + kill, 2.5D));
    }

    assertThat(remaining()).isCloseTo(45_000L, within(SLACK));
  }

  @Test
  void aDeathSaveComesBackNoSoonerThanNinetySeconds() {
    hunter.relearn(AbilitySlot.SECOND, 3);
    mark();
    hunter.bench.player.setHealth(6D);
    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 30D);
    hunter.bench.advance(LANDING_TICKS);

    for (int kill = 0; kill < 12; kill++) {
      capKill(hunter.zombie(0.5D + kill, 2.5D));
    }

    assertThat(remaining()).isCloseTo(90_000L, within(SLACK));
  }

  @Test
  void theRewindLandsInAFrenzyAtTheLowestHealthWithoutHunger() {
    hunter.relearn(AbilitySlot.SECOND, 1);
    hunter.bench.player.setHealth(4D);

    rewind();

    BloodFrenzy.Grant grant = frenzy.lastGrant(hunter.bench.player);
    assertThat(grant).isNotNull();
    assertThat(grant.scale()).isCloseTo(frenzy.getScale(1, 0.2D), within(1.0E-6D));
    assertThat(hunter.bench.player.hasEffect(Id.minecraft("hunger"))).isFalse();
  }

  @Test
  void theRewindRaisesTheRampOnTheLastTargetToHalfTheCap() {
    hunter.relearn(AbilitySlot.SECOND, 1);
    HunterMob prey = hunter.zombie(0.5D, 2.5D);
    hunter.hit(prey, 1D);

    rewind();

    assertThat(stacks(prey)).isEqualTo((int) Math.ceil(cap() * 0.5D));
  }

  @Test
  void withoutTheAbilityTheRewindBringsNoFrenzy() {
    rewind();

    assertThat(frenzy.lastGrant(hunter.bench.player)).isNull();
  }

  private int cap() {
    return apex.getRampCap(3);
  }

  private int stacks(FakeLiving target) {
    return apex.ramps.stacks(hunter.bench.player.uuid(), target.uuid(), apex.getDecayMillis(),
        System.currentTimeMillis());
  }

  private void capKill(FakeLiving victim) {
    apex.ramps.set(hunter.bench.player.uuid(), victim.uuid(), cap(), System.currentTimeMillis());
    hunter.kill(victim);
  }

  private long remaining() {
    return ChronosHourglassGuard.DEATH_SAVE.remaining(hunter.bench.player, System.currentTimeMillis());
  }

  /** Leaves a rewind mark where the player stands, with their health now. */
  private void mark() {
    Loc here = hunter.bench.player.location();
    hunter.bench.adapt.post(new PlayerMoveEvent(hunter.bench.player, here, here));
  }

  /** Marks here, heals, walks off and rewinds with a sneak swap, then lets the rewind land. */
  private void rewind() {
    mark();
    hunter.bench.player.setHealth(20D);
    hunter.bench.player.moveTo(new Loc(hunter.bench.world, 10.5D, SignatureBench.Y, 0.5D));
    hunter.bench.player.setSneaking(true);
    hunter.bench.adapt.post(new PlayerSwapHandItemsEvent(hunter.bench.player, FakeItem.empty(), FakeItem.empty()));
    hunter.bench.player.setSneaking(false);
    hunter.bench.advance(LANDING_TICKS);
  }
}
