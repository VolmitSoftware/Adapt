package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.adaptation.discovery.InsightReads;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Blocking, second ability: Known Habits blocks hits from behind and the sides by studied mobs. */
class KnownHabitsTest {
  private static final Id ZOMBIE = Id.minecraft("zombie");
  private static final long HOLD = 500L;

  @TempDir
  Path data;

  private SignatureBench bench;
  private DiscoveryMob behind;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillBlocking.class));
    behind = DiscoveryMob.zombie(bench, 0.5D, -3.5D);
    bench.player.holding(FakeItem.tool("shield", 336));
    bench.player.setBlocking(true);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aStudiedZombieStrikingFromBehindIsBlockedAndWearsTheShield() {
    learn(1);
    study();
    List<AdaptEffectEvent> cues = DiscoveryBench.cues(bench, "known_habits");

    EntityDamageByEntityEvent hit = strike(behind);
    bench.advance(2);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(bench.player.inventory().mainHand().damage()).isEqualTo(4);
    assertThat(cues).hasSize(1);
  }

  @Test
  void anUnstudiedMobFromBehindIsNotBlockedAtLevelOne() {
    learn(1);

    assertThat(strike(behind).isCancelled()).isFalse();
  }

  @Test
  void aMobReadWithInsightIsNotBlockedAtLevelOne() {
    learn(1);
    read(behind);

    assertThat(strike(behind).isCancelled()).isFalse();
  }

  @Test
  void aMobReadWithInsightIsBlockedAtLevelTwo() {
    learn(2);
    read(behind);

    assertThat(strike(behind).isCancelled()).isTrue();
  }

  @Test
  void theTopLevelFeedsAFlankBlockToTheBlockListeners() {
    learn(3);
    study();
    int[] heard = {0};
    Subscription listener = MirrorGuard.onBlocked((PlayerRef guard, EntityDamageByEntityEvent hit) -> heard[0]++);

    strike(behind);
    listener.cancel();

    assertThat(heard[0]).isEqualTo(1);
  }

  @Test
  void aLowerLevelFlankBlockStaysOutOfTheBlockListeners() {
    learn(1);
    study();
    int[] heard = {0};
    Subscription listener = MirrorGuard.onBlocked((PlayerRef guard, EntityDamageByEntityEvent hit) -> heard[0]++);

    strike(behind);
    listener.cancel();

    assertThat(heard[0]).isZero();
  }

  @Test
  void aReadOlderThanTheWindowNoLongerCounts() {
    learn(2);
    long old = AdaptApi.clock().millis() - 11_000L;
    InsightReads.observe(bench.player, behind, old - HOLD, HOLD);
    InsightReads.observe(bench.player, behind, old, HOLD);

    assertThat(strike(behind).isCancelled()).isFalse();
  }

  @Test
  void aStudiedArrowFromBehindIsBlockedToo() {
    learn(1);
    study();
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(bench.world, 0.5D, SignatureBench.Y + 1, -2D)));
    arrow.setShooter(behind);
    arrow.setVelocity(new Vec3(0D, 0D, 1.5D));

    EntityDamageByEntityEvent hit = bench.adapt.post(new EntityDamageByEntityEvent(bench.player, arrow, behind,
        DamageCause.PROJECTILE, Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY));

    assertThat(hit.isCancelled()).isTrue();
  }

  @Test
  void aReadPlayerIsNeverBlockedFromTheFlank() {
    learn(3);
    FakePlayer foe = bench.platform.player("Foe", 0.5D, SignatureBench.Y, -3.5D);
    read(foe);

    EntityDamageByEntityEvent hit = bench.adapt.post(new EntityDamageByEntityEvent(bench.player, foe, foe, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 4D, false, FinalDamage.IDENTITY));

    assertThat(hit.isCancelled()).isFalse();
  }

  @Test
  void aStudiedMobInFrontIsLeftToTheVanillaShield() {
    learn(1);
    study();
    DiscoveryMob front = DiscoveryMob.zombie(bench, 0.5D, 3.5D);

    assertThat(strike(front).isCancelled()).isFalse();
  }

  @Test
  void withoutTheShieldRaisedNothingIsBlocked() {
    learn(1);
    study();
    bench.player.setBlocking(false);

    assertThat(strike(behind).isCancelled()).isFalse();
  }

  @Test
  void anAxeDisabledShieldBlocksNothing() {
    learn(1);
    study();
    bench.player.setBlocking(false);
    bench.player.setCooldown(Id.minecraft("shield"), 100);
    bench.player.setBlocking(true);

    assertThat(strike(behind).isCancelled()).isFalse();
  }

  private void learn(int level) {
    bench.ability("discovery", "blocking", AbilitySlot.SECOND, level);
    assertThat(bench.handler("discovery", "blocking", AbilitySlot.SECOND, KnownHabits.class)).isNotNull();
    bench.upgrade("discovery", ExplorersLuck.class, 1);
  }

  private void study() {
    SpeciesNotes.record(PlayerApi.profile(bench.profile), ZOMBIE, 0.1D, 1000D);
  }

  private void read(LivingRef target) {
    long now = AdaptApi.clock().millis();
    InsightReads.observe(bench.player, target, now - HOLD, HOLD);
    InsightReads.observe(bench.player, target, now, HOLD);
  }

  private EntityDamageByEntityEvent strike(DiscoveryMob mob) {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, mob, mob, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));
  }
}
