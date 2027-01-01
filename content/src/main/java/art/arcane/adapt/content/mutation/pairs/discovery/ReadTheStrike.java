package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingPerfectGuard;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Discovery leading Blocking, first ability: a creature you look at with Insight has its next attack on you parried as
 * a Perfect Guard, while you hold a shield, raised or not.
 */
public final class ReadTheStrike extends PairAbility<ReadTheStrike.Config> {
  private final GazeTimer gaze = new GazeTimer();
  private final Map<UUID, Read> reads = playerState();
  private final Map<UUID, Long> creatureReady = new ConcurrentHashMap<>();

  public ReadTheStrike(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("target"));
    setInterval(250);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(windowMillis(level), 1), 1);
    statLore(v, Format.duration(creatureCooldownMillis(level), 0), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> {
          GazeTimer.Gaze look = getActiveLevel(player) <= 0 ? null : gaze.look(player, getConfig().gazeRange);
          if (look != null) {
            reads.put(player.uuid(), new Read(look.target().uuid(), System.currentTimeMillis()));
          }
        });
      }
    }
    long now = System.currentTimeMillis();
    creatureReady.values().removeIf((Long ready) -> ready < now);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (reads.isEmpty() || !(e.entity() instanceof PlayerRef player)) {
      return;
    }
    LivingRef attacker = attacker(e.damager());
    Read read = attacker == null ? null : reads.get(player.uuid());
    int level = getActiveLevel(player);
    long now = System.currentTimeMillis();
    if (read == null || level <= 0 || !read.creature().equals(attacker.uuid()) || now - read.at() > windowMillis(level)
        || creatureReady.getOrDefault(attacker.uuid(), 0L) > now || !shielded(player)) {
      return;
    }
    fire(player, attacker, null, false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    gaze.forget(e.player().uuid());
    reads.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef attacker = use.target();
    if (e == null || attacker == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    e.setCancelled(true);
    reads.remove(player.uuid());
    creatureReady.put(attacker.uuid(), System.currentTimeMillis() + creatureCooldownMillis(use.level()));
    Vec3 push = attacker.location().position().subtract(player.location().position());
    if (push.lengthSquared() > 1.0E-4D) {
      attacker.setVelocity(push.normalize().multiply(getConfig().knockback).withY(0.25D));
    }
    cue(player, FxCue.of(DiscoveryDeclarations.CUE_PARRY), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter ignored) -> {
    });
    BlockingPerfectGuard.parryFlash(this, player);
    if (!Mutations.farmed(player, attacker)) {
      player.giveExp(getConfig().experiencePerParry);
    }
    return Outcome.INSTANT;
  }

  static boolean shielded(PlayerRef player) {
    return BlockingShields.isShield(player.inventory().hand(Hand.MAIN_HAND)) || BlockingShields.isShield(player.inventory().hand(Hand.OFF_HAND));
  }

  static LivingRef attacker(EntityRef damager) {
    if (damager instanceof ProjectileRef projectile && projectile.shooter() instanceof LivingRef shooter) {
      return shooter;
    }
    return damager instanceof LivingRef living ? living : null;
  }

  @Override
  public void unregister() {
    gaze.clear();
    creatureReady.clear();
    super.unregister();
  }

  long windowMillis(int level) {
    return Math.max(0L, byLevel(getConfig().windowMillisByLevel, level));
  }

  long creatureCooldownMillis(int level) {
    return Math.max(0L, byLevel(getConfig().creatureCooldownMillisByLevel, level));
  }

  private record Read(UUID creature, long at) {
  }

  @ConfigDescription("A creature you look at has its next attack on you parried while you hold a shield.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long after you look away the parry stays ready, at levels 1, 2 and 3, in milliseconds.", impact = "Higher values forgive looking away sooner.")
    long[] windowMillisByLevel = {1500L, 2000L, 3000L};
    @ConfigDoc(value = "How long before the same creature can be parried again, at levels 1, 2 and 3, in milliseconds.", impact = "Lower values parry one creature more often.")
    long[] creatureCooldownMillisByLevel = {20_000L, 15_000L, 10_000L};
    @ConfigDoc(value = "Experience points each parry pays, never for a farmed creature.", impact = "Higher values pay more per parry.")
    int experiencePerParry = 3;
    @ConfigDoc(value = "Speed the parried creature is pushed back with.", impact = "Higher values push it farther.")
    double knockback = 0.6D;
    @ConfigDoc(value = "Farthest a creature can be read from, in blocks.", impact = "Higher values read creatures from farther away.")
    double gazeRange = 16D;
  }
}
