package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.SafeTeleport;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityRegainHealthEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Blocking leading Chronos, third ability: a hit that lands just after you lowered your shield to swing is rewound.
 * The damage comes back over a second and the attacker is put back where it stood a second ago, or pushed away when
 * it is a player or cannot be moved.
 */
public final class Hindsight extends ShieldAbility<Hindsight.Config> {
  private static final double GROUND_FRICTION = 2.2D;
  private final Map<UUID, Long> loweredAt = playerState();
  private final Map<UUID, Map<UUID, Deque<Sample>>> trails = playerState();

  public Hindsight(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spyglass"), Hook.BLOCK);
    setInterval(250);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void unregister() {
    loweredAt.clear();
    trails.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(getConfig().windowMillis, 1), 1);
    statLore(v, Format.duration(cooldownMillis(level), 0), 2);
  }

  @Override
  protected void onLowered(PlayerRef defender) {
    loweredAt.put(defender.uuid(), AdaptApi.clock().millis());
  }

  @Override
  public void onTick() {
    for (PlayerProfile profile : learnedCandidates(AdaptApi.clock().millis())) {
      PlayerRef p = profile.player();
      if (p != null) {
        AdaptApi.scheduler().runEntity(p, () -> sample(p));
      }
    }
  }

  /** Remembers where nearby creatures stand while the shield is up and through the window after it drops. */
  private void sample(PlayerRef p) {
    long now = AdaptApi.clock().millis();
    Long lowered = loweredAt.get(p.uuid());
    boolean watching = getActiveLevel(p) > 0 && usable()
        && ((p.isBlocking() && BlockingShields.held(this, p)) || (lowered != null && now - lowered <= getConfig().windowMillis));
    if (!watching) {
      trails.remove(p.uuid());
      return;
    }
    Map<UUID, Deque<Sample>> mine = trails.computeIfAbsent(p.uuid(), (UUID id) -> new ConcurrentHashMap<>());
    Set<UUID> seen = new HashSet<>();
    double reach = getConfig().sampleRadius;
    for (EntityRef near : p.nearbyEntities(reach, reach, reach)) {
      if (!(near instanceof LivingRef creature) || near instanceof PlayerRef || !creature.isValid() || creature.isDead()
          || seen.size() >= getConfig().maxTracked) {
        continue;
      }
      seen.add(creature.uuid());
      Deque<Sample> trail = mine.computeIfAbsent(creature.uuid(), (UUID id) -> new ArrayDeque<>());
      synchronized (trail) {
        trail.addLast(new Sample(now, creature.location()));
        while (!trail.isEmpty() && now - trail.peekFirst().at() > getConfig().historyMillis + getConfig().windowMillis) {
          trail.removeFirst();
        }
      }
    }
    mine.keySet().retainAll(seen);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGHEST)
  public void hit(EntityDamageByEntityEvent e) {
    if (AbilityDamage.dealing() || !(e.entity() instanceof PlayerRef p) || getActiveLevel(p) <= 0 || !usable()) {
      return;
    }
    Long lowered = loweredAt.get(p.uuid());
    LivingRef attacker = BlockingParry.attacker(e.damager());
    if (lowered == null || AdaptApi.clock().millis() - lowered > getConfig().windowMillis || attacker == null
        || attacker.uuid().equals(p.uuid()) || p.isBlocking() || BlockingShields.blocker(this, e) != null) {
      return;
    }
    fire(p, attacker, attacker.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    PlayerRef p = use.player();
    LivingRef attacker = use.target() instanceof LivingRef living ? living : null;
    if (hit == null || attacker == null || hit.finalDamage() <= 0D) {
      return Outcome.MISSED;
    }
    int level = use.level();
    loweredAt.remove(p.uuid());
    long hitAt = AdaptApi.clock().millis();
    refund(p, hit.finalDamage());
    HudStatus.cooldown(p, this, cooldownMillis(level));
    AdaptApi.scheduler().runEntity(attacker, () -> rewind(p, attacker, hitAt));
    return Outcome.QUIET;
  }

  /** Gives the damage back in equal steps over the heal window, never more than was taken. */
  private void refund(PlayerRef p, double damage) {
    Config c = getConfig();
    int steps = Math.max(1, c.healSteps);
    double share = damage / steps;
    long gap = Math.max(1, c.healTicks / steps);
    for (int step = 1; step <= steps; step++) {
      AdaptApi.scheduler().runEntity(p, () -> {
        if (p.isValid() && !p.isDead()) {
          p.regainHealth(share, EntityRegainHealthEvent.Reason.MAGIC);
        }
      }, gap * step);
    }
    GuardFx.cue(this, p, BlockingDeclarations.CUE_HINDSIGHT_MEND, FxArgs.builder().integer("ticks", c.healTicks).build(),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .particle(Particles.HEART, 3, 0D, 1.6D, 0D, 0.3D, 0D)
            .sound(Sounds.BLOCK_NOTE_BLOCK_HAT, 0.6F, 1.5F));
  }

  private void rewind(PlayerRef p, LivingRef attacker, long hitAt) {
    if (!attacker.isValid() || attacker.isDead()) {
      return;
    }
    Loc before = attacker.location();
    Loc old = attacker instanceof PlayerRef ? null : earlier(p, attacker, hitAt - getConfig().historyMillis);
    boolean moved = old != null && old.position().distance(before.position()) >= getConfig().minRelocateBlocks
        && SafeTeleport.moveEntity(this, p, attacker, old);
    Vec3 delta = moved ? old.position().subtract(before.position()) : push(p, attacker);
    GuardFx.cue(this, before, BlockingDeclarations.CUE_HINDSIGHT, FxArgs.builder().vector("to", delta).flag("moved", moved)
            .number("height", attacker.height()).build(),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .line(Particles.REVERSE_PORTAL, delta.x(), delta.y() + 1D, delta.z(), 10)
            .sound(Sounds.BLOCK_BEACON_DEACTIVATE, 0.7F, 1.8F));
  }

  /** The sample nearest {@code target} time, or null when the creature was not watched long enough to say. */
  private Loc earlier(PlayerRef p, LivingRef attacker, long target) {
    Map<UUID, Deque<Sample>> mine = trails.get(p.uuid());
    Deque<Sample> trail = mine == null ? null : mine.get(attacker.uuid());
    if (trail == null) {
      return null;
    }
    Sample best = null;
    synchronized (trail) {
      for (Sample sample : trail) {
        if (best == null || Math.abs(sample.at() - target) < Math.abs(best.at() - target)) {
          best = sample;
        }
      }
    }
    return best == null || Math.abs(best.at() - target) > getConfig().sampleToleranceMillis ? null : best.where();
  }

  /** Shoves {@code attacker} straight away from the player; the way it went, zero when refused. */
  private Vec3 push(PlayerRef p, LivingRef attacker) {
    if (!canDamageTarget(p, attacker)) {
      return Vec3.ZERO;
    }
    Vec3 away = attacker.location().position().subtract(p.location().position()).withY(0D);
    Vec3 along = away.lengthSquared() < 1.0E-6D ? GuardFx.level(p) : away.normalize();
    double speed = getConfig().pushBlocks / GROUND_FRICTION;
    attacker.setVelocity(along.multiply(speed).add(0D, getConfig().pushLift, 0D));
    return along.multiply(getConfig().pushBlocks);
  }

  private record Sample(long at, Loc where) {
  }

  @ConfigDescription("A hit that lands just after you lower your shield is rewound: the damage comes back and the attacker is put back where it stood.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long after lowering the shield a hit is rewound, in milliseconds.", impact = "Higher values cover more of the gap.")
    long windowMillis = 1_500L;
    @ConfigDoc(value = "How far back an attacker is put, in milliseconds.", impact = "Higher values undo more of its approach.")
    long historyMillis = 1_000L;
    @ConfigDoc(value = "Longest gap between the wanted time and the nearest remembered position, in milliseconds.", impact = "Higher values accept older positions.")
    long sampleToleranceMillis = 500L;
    @ConfigDoc(value = "Blocks a player, or a creature that cannot be moved back, is pushed away.", impact = "Higher values push farther.")
    double pushBlocks = 3D;
    @ConfigDoc(value = "Upward speed added to the push.", impact = "Higher values lift the pushed attacker more.")
    double pushLift = 0.2D;
    @ConfigDoc(value = "Smallest move back, in blocks, that counts as a rewind; closer attackers are pushed instead.", impact = "Higher values push more often.")
    double minRelocateBlocks = 1D;
    @ConfigDoc(value = "Ticks the damage takes to come back.", impact = "Higher values heal slower.")
    int healTicks = 20;
    @ConfigDoc(value = "Equal heals the refund is split into.", impact = "Higher values smooth the refund.")
    int healSteps = 5;
    @ConfigDoc(value = "Blocks around you whose creatures are remembered.", impact = "Higher values remember more attackers.")
    double sampleRadius = 16D;
    @ConfigDoc(value = "Most creatures remembered at once.", impact = "Caps the work done each sweep.")
    int maxTracked = 24;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
