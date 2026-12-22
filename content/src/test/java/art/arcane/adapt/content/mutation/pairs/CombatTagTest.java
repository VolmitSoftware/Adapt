package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CombatTagTest {
  private static final long WINDOW = 10_000L;

  @TempDir
  Path data;

  private SignatureBench bench;
  private final CombatTag.Feed feed = new CombatTag.Feed();

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillHunter.class));
    CombatTag.clear();
  }

  @AfterEach
  void stop() {
    CombatTag.clear();
    bench.close();
  }

  @Test
  void dealtTakenAndEitherAreKeptApart() {
    TargetRulesTest.Mob zombie = monster(2D);

    hit(zombie, bench.player, bench.player);

    assertThat(CombatTag.since(bench.player, CombatTag.Side.DEALT, false)).isLessThan(WINDOW);
    assertThat(CombatTag.since(bench.player, CombatTag.Side.TAKEN, false)).isEqualTo(Long.MAX_VALUE);
    assertThat(CombatTag.since(bench.player, CombatTag.Side.EITHER, false)).isLessThan(WINDOW);
    assertThat(CombatTag.since(bench.player, CombatTag.Side.DEALT, true)).isEqualTo(Long.MAX_VALUE);
    assertThat(CombatTag.inCombat(bench.player, WINDOW)).isTrue();

    hit(bench.player, zombie, zombie);

    assertThat(CombatTag.since(bench.player, CombatTag.Side.TAKEN, false)).isLessThan(WINDOW);
    assertThat(CombatTag.hitBy(bench.player, zombie, WINDOW)).isTrue();
    assertThat(CombatTag.hit(bench.player, zombie, CombatTag.Via.MELEE, WINDOW)).isTrue();
  }

  @Test
  void anArrowCountsAsItsShootersHitAndStaysListedWhileItIsInTheWorld() {
    TargetRulesTest.Mob zombie = monster(4D);
    FakeProjectile arrow = arrow();

    hit(zombie, arrow, bench.player);

    assertThat(CombatTag.hit(bench.player, zombie, CombatTag.Via.PROJECTILE, WINDOW)).isTrue();
    assertThat(CombatTag.hit(bench.player, zombie, CombatTag.Via.MELEE, WINDOW)).isFalse();
    assertThat(CombatTag.stuckArrows(bench.player, zombie)).containsExactly(arrow.uuid());

    arrow.remove();

    assertThat(CombatTag.stuckArrows(bench.player, zombie)).isEmpty();
  }

  @Test
  void aPetBiteIsCreditedToItsOwner() {
    TargetRulesTest.Mob zombie = monster(3D);
    TargetRulesTest.Mob wolf = TargetRulesTest.Mob.at(bench.platform, "wolf", 2D);
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(bench.player.uuid());

    hit(zombie, wolf, wolf);

    assertThat(CombatTag.hit(bench.player, zombie, CombatTag.Via.PET, WINDOW)).isTrue();
    assertThat(CombatTag.biters(bench.player, zombie, WINDOW)).containsExactly(wolf);
    assertThat(CombatTag.hit(bench.player, zombie, CombatTag.Via.MELEE, WINDOW)).isFalse();
  }

  @Test
  void aFarmedZombieDoesNotStartCombat() {
    TargetRulesTest.Mob farmed = monster(2D);
    MobOrigin.record(farmed, CreatureSpawnEvent.Reason.SPAWNER);

    hit(farmed, bench.player, bench.player);
    hit(bench.player, farmed, farmed);
    feed.on(new EntityTargetEvent(farmed, bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER));

    assertThat(CombatTag.inCombat(bench.player, WINDOW)).isFalse();
    assertThat(CombatTag.since(bench.player, CombatTag.Side.DEALT, false)).isLessThan(WINDOW);
  }

  @Test
  void aHostileTakingAimCountsOnlyTowardCombat() {
    TargetRulesTest.Mob zombie = monster(2D);

    feed.on(new EntityTargetEvent(zombie, bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER));

    assertThat(CombatTag.inCombat(bench.player, WINDOW)).isTrue();
    assertThat(CombatTag.since(bench.player, CombatTag.Side.TAKEN, false)).isEqualTo(Long.MAX_VALUE);
    assertThat(CombatTag.hitBy(bench.player, zombie, WINDOW)).isFalse();
  }

  @Test
  void pvpCountsOnlyPlayersAndEndsWithItsWindow() {
    FakePlayer rival = bench.platform.player("Rival", 2D, SignatureBench.Y, 0D);
    hit(monster(3D), bench.player, bench.player);
    assertThat(CombatTag.inPvp(bench.player, WINDOW)).isFalse();

    hit(bench.player, rival, rival);

    assertThat(CombatTag.inPvp(bench.player, WINDOW)).isTrue();
    assertThat(CombatTag.inPvp(rival, WINDOW)).isTrue();
    assertThat(CombatTag.recentAttackers(bench.player, WINDOW)).containsExactly(rival);
    assertThat(CombatTag.since(bench.player, CombatTag.Side.TAKEN, true)).isLessThan(WINDOW);

    nextMilli();

    assertThat(CombatTag.inPvp(bench.player, 0L)).isFalse();
    assertThat(CombatTag.recentAttackers(bench.player, 0L)).isEmpty();
  }

  @Test
  void quittingClearsThePlayersHits() {
    hit(monster(2D), bench.player, bench.player);

    new PairStateCleanup(CombatTag::forget, CombatTag::clear).on(new PlayerQuitEvent(bench.player));

    assertThat(CombatTag.since(bench.player, CombatTag.Side.EITHER, false)).isEqualTo(Long.MAX_VALUE);
    assertThat(CombatTag.inCombat(bench.player, WINDOW)).isFalse();
  }

  @Test
  void aCancelledHitIsNotRecorded() {
    EntityDamageByEntityEvent e = event(monster(2D), bench.player, bench.player);
    e.setCancelled(true);

    feed.on(e);

    assertThat(CombatTag.since(bench.player, CombatTag.Side.EITHER, false)).isEqualTo(Long.MAX_VALUE);
  }

  private TargetRulesTest.Mob monster(double x) {
    TargetRulesTest.Mob zombie = TargetRulesTest.Mob.at(bench.platform, "zombie", x);
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    return zombie;
  }

  private FakeProjectile arrow() {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(bench.world, 3D, SignatureBench.Y, 0D)));
    arrow.trait(EntityTrait.ARROW);
    arrow.setShooter(bench.player);
    bench.platform.host().track(arrow);
    return arrow;
  }

  private void hit(LivingRef victim, EntityRef damager, EntityRef causing) {
    feed.on(event(victim, damager, causing));
  }

  private static EntityDamageByEntityEvent event(LivingRef victim, EntityRef damager, EntityRef causing) {
    return new EntityDamageByEntityEvent(victim, damager, causing, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 2D, false, FinalDamage.IDENTITY);
  }

  private static void nextMilli() {
    long now = AdaptApi.clock().millis();
    while (AdaptApi.clock().millis() <= now) {
      Thread.onSpinWait();
    }
  }
}
