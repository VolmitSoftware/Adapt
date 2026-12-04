package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.agility.AgilityDodge;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.RayHit;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Agility leading Discovery, third ability: a creature you studied by looking at it is easier to dodge, its shots
 * slipping past even while you walk and more often while you sprint.
 */
public final class StudiedDodge extends PairAbility<StudiedDodge.Config> {
  private static final Rgb STUDIED = new Rgb(180, 200, 255);
  private final Map<UUID, Map<UUID, Long>> studied = playerState();
  private final Map<UUID, Long> lookedAt = playerState();

  public StudiedDodge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("map"));
    requires(Untouchable.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().memoryTicksByLevel, level) * 50L, 0), 1);
    statLore(v, Format.f(byLevel(getConfig().chanceFactorByLevel, level), 2) + "x", 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    long now = AgilityMoves.now();
    if (now - lookedAt.getOrDefault(player.uuid(), Long.MIN_VALUE / 2) < getConfig().lookTicks
        || getActiveLevel(player) <= 0) {
      return;
    }
    lookedAt.put(player.uuid(), now);
    Loc eye = player.eyeLocation();
    RayHit hit = player.world().rayTraceEntityHit(eye.position(), eye.direction(), getConfig().lookRange, 0.3D,
        (EntityRef candidate) -> candidate instanceof LivingRef && !candidate.uuid().equals(player.uuid()));
    EntityRef seen = hit == null ? null : hit.entity();
    if (seen == null) {
      return;
    }
    Map<UUID, Long> known = studied.computeIfAbsent(player.uuid(), (UUID ignored) -> new ConcurrentHashMap<>());
    Long before = known.put(seen.uuid(), now);
    if (before == null && MarkPort.current().renders(player)) {
      MarkPort.current().entity(getId().toString(), seen.uuid().toString(), player, seen,
          new MarkStyle(STUDIED, 0.35F, 1.0F, false, false), (int) byLevel(getConfig().memoryTicksByLevel, getActiveLevel(player)));
    }
    if (known.size() > getConfig().maxRemembered) {
      long memory = byLevel(getConfig().memoryTicksByLevel, getActiveLevel(player));
      known.values().removeIf((Long seenAt) -> now - seenAt > memory);
    }
  }

  /** Runs before Untouchable's HIGHEST sidestep, adding to its chance against studied shooters. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !(e.damager() instanceof ProjectileRef shot)
        || shot.shooterId() == null) {
      return;
    }
    int level = getActiveLevel(player);
    Map<UUID, Long> known = studied.get(player.uuid());
    Long at = known == null ? null : known.get(shot.shooterId());
    if (level <= 0 || at == null || AgilityMoves.now() - at > byLevel(getConfig().memoryTicksByLevel, level)) {
      return;
    }
    Untouchable guard = AgilityMoves.untouchable();
    int guardLevel = AgilityMoves.level(guard, player);
    if (guardLevel <= 0) {
      return;
    }
    double base = guard.getDodgeChance(guardLevel);
    double factor = byLevel(getConfig().chanceFactorByLevel, level);
    double chance = player.isSprinting() ? base * (factor - 1D) / Math.max(1.0E-6D, 1D - base) : base;
    if (ThreadLocalRandom.current().nextDouble() < Math.min(1D, chance)) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || !(e.damager() instanceof ProjectileRef shot)) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    AgilityDodge.sidestep(this, use.player(), shot);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Shots from a creature you studied slip past even while you walk, and more often while you sprint.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks a studied creature is remembered at levels 1, 2 and 3.", impact = "Higher values keep the edge longer after you look away.")
    long[] memoryTicksByLevel = {400L, 600L, 800L};
    @ConfigDoc(value = "Untouchable's dodge chance against a studied shooter while sprinting, as a multiple, at levels 1, 2 and 3.", impact = "Higher values dodge studied shooters more often.")
    double[] chanceFactorByLevel = {1.25D, 1.5D, 2D};
    @ConfigDoc(value = "Ticks between checks of what you look at.", impact = "Lower values notice creatures sooner but cost more.")
    long lookTicks = 5L;
    @ConfigDoc(value = "Farthest a creature can be and still be studied, in blocks.", impact = "Higher values study creatures from farther away.")
    double lookRange = 24D;
    @ConfigDoc(value = "Studied creatures remembered before old ones are forgotten.", impact = "Higher values remember more at once.")
    int maxRemembered = 32;
  }
}
