package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.InsightReads;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Discovery leading Chronos, second ability: a creature you have read with Insight moves through slower time. Its own
 * melee swings land late, and its shots fly slower with their damage raised to match, so you get time to react and
 * not a hidden damage cut.
 */
public final class SeenItComing extends PairAbility<SeenItComing.Config> {
  static final Id CUE = Id.adapt("discovery/seen_it_coming");
  static final int MODE_SWING = 0;
  static final int MODE_SHOT = 1;
  static final int MODE_AURA = 2;
  private static final Id MOB_ATTACK = Id.minecraft("mob_attack");
  private static final Id RAVAGER = Id.minecraft("ravager");
  private static final Id ALLAY_TAKEN = Id.minecraft("entity.allay.item_taken");

  private final Map<UUID, Map<UUID, Long>> landed = new ConcurrentHashMap<>();

  public SeenItComing(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobweb"));
    setInterval(500);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().intervalFactorByLevel, level), 2) + "x", 1);
    statLore(v, Format.pc(byLevel(getConfig().projectileSpeedByLevel, level), 0), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    long now = AdaptApi.clock().millis();
    for (PlayerProfile data : learnedCandidates(now)) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> aura(player));
      }
    }
  }

  private void aura(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    for (LivingRef mob : slowed(player, level)) {
      AdaptApi.scheduler().runEntity(mob, () -> cue(mob.location(), new FxCue(CUE, FxArgs.builder()
          .integer("mode", MODE_AURA).number("height", mob.height()).build()), FxPriority.AMBIENT, FxKind.AESTHETIC,
          player, (FxEmitter fx) -> fx.particle(Particles.END_ROD, 1, 0D, mob.height() * 0.6D, 0D, 0.25D, 0.002D)));
    }
  }

  /** The creatures this player reads right now, newest first, up to the most the level slows at once. */
  List<LivingRef> slowed(PlayerRef player, int level) {
    List<LivingRef> reads = InsightReads.recent(player, lingerMillis(level));
    return reads.size() > maxMobs(level) ? reads.subList(0, maxMobs(level)) : reads;
  }

  private boolean isSlowed(PlayerRef player, int level, EntityRef mob) {
    for (LivingRef read : slowed(player, level)) {
      if (read.uuid().equals(mob.uuid())) {
        return true;
      }
    }
    return false;
  }

  /**
   * A mob's own melee swing on a player who has read it: the swing is cancelled when the mob's last landed hit on that
   * player is newer than its attack interval times the factor. Only {@code mob_attack} damage dealt directly by the
   * mob counts; explosions, fangs, thorns, sonic booms and every other damage it causes pass untouched.
   */
  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !(e.damager() instanceof LivingRef mob) || mob instanceof PlayerRef
        || !MOB_ATTACK.equals(e.damageType()) || !e.damager().uuid().equals(e.causingEntity().uuid())) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || !isSlowed(player, level, mob)) {
      return;
    }
    if (RAVAGER.equals(mob.type()) && e.damage() <= getConfig().roarDamage) {
      return;
    }
    long now = AdaptApi.clock().millis();
    Map<UUID, Long> own = landed.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentHashMap<>());
    own.values().removeIf((Long at) -> now - at > getConfig().forgetMillis);
    Long last = own.get(mob.uuid());
    double stretched = getConfig().attackIntervalMillis * factor(mob, level);
    if (last != null && now - last < stretched && fire(player, mob, mob.location(), false, new Swing(mob))) {
      e.setCancelled(true);
      return;
    }
    own.put(mob.uuid(), now);
  }

  /** A shot from a read mob aimed at the reader flies slower, with its base damage raised by the same factor. */
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef shot = e.projectile();
    if (!(shot.shooter() instanceof LivingRef mob) || mob instanceof PlayerRef) {
      return;
    }
    Vec3 flight = shot.velocity();
    if (flight.lengthSquared() < 1.0E-6D) {
      return;
    }
    Vec3 heading = flight.normalize();
    double cosine = Math.cos(Math.toRadians(getConfig().aimDegrees));
    for (PlayerRef player : shot.world().players()) {
      int level = getActiveLevel(player);
      if (level <= 0 || !isSlowed(player, level, mob)) {
        continue;
      }
      Vec3 toPlayer = player.location().position().add(0D, player.height() * 0.5D, 0D).subtract(shot.location().position());
      double distance = toPlayer.length();
      if (distance > getConfig().aimRange || distance < 1.0E-6D || toPlayer.multiply(1D / distance).dot(heading) < cosine) {
        continue;
      }
      fire(player, mob, shot.location(), false, new Shot(shot, mob));
      return;
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Swing swing = context(Swing.class);
    if (swing != null) {
      cue(swing.mob().location(), new FxCue(CUE, FxArgs.builder().integer("mode", MODE_SWING)
          .number("height", swing.mob().height()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
          (FxEmitter fx) -> fx.particle(Particles.END_ROD, 3, 0D, swing.mob().height() * 0.6D, 0D, 0.2D, 0.01D)
              .sound(ALLAY_TAKEN, 0.4F, 0.5F));
      return Outcome.QUIET;
    }
    Shot shot = context(Shot.class);
    if (shot == null || !shot.projectile().isValid()) {
      return Outcome.MISSED;
    }
    double speed = speed(shot.mob(), use.level());
    ProjectileRef arrow = shot.projectile();
    arrow.setVelocity(arrow.velocity().multiply(speed));
    double damage = arrow.damage();
    if (Double.isFinite(damage)) {
      arrow.setDamage(damage / speed);
    }
    Vec3 path = arrow.velocity();
    cue(arrow.location(), new FxCue(CUE, FxArgs.builder().integer("mode", MODE_SHOT)
        .number("dx", path.x()).number("dy", path.y()).number("dz", path.z()).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.particle(Particles.END_ROD, 2, 0D, 0D, 0D, 0.05D, 0.005D));
    return Outcome.QUIET;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    if (!landed.isEmpty()) {
      UUID dead = e.entity().uuid();
      landed.values().forEach((Map<UUID, Long> own) -> own.remove(dead));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    landed.remove(e.player().uuid());
  }

  @Override
  public void unregister() {
    landed.clear();
    super.unregister();
  }

  /** The attack interval factor for {@code mob}: bosses get {@code bossShare} of the stretch. */
  double factor(LivingRef mob, int level) {
    double full = Math.max(1D, byLevel(getConfig().intervalFactorByLevel, level));
    return TargetRules.isBoss(mob) ? 1D + (full - 1D) * getConfig().bossShare : full;
  }

  /** The share of its speed a shot from {@code mob} keeps: bosses lose {@code bossShare} of the slowing. */
  double speed(LivingRef mob, int level) {
    double kept = Math.max(0.05D, Math.min(1D, byLevel(getConfig().projectileSpeedByLevel, level)));
    return TargetRules.isBoss(mob) ? 1D - (1D - kept) * getConfig().bossShare : kept;
  }

  long lingerMillis(int level) {
    return Math.max(500L, byLevel(getConfig().lingerMillisByLevel, level));
  }

  int maxMobs(int level) {
    return Math.max(1, byLevel(getConfig().maxMobsByLevel, level));
  }

  private record Swing(LivingRef mob) {
  }

  private record Shot(ProjectileRef projectile, LivingRef mob) {
  }

  @ConfigDescription("Creatures you have read with Insight swing late and shoot slowly for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a read keeps its creature slowed after the look, at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep creatures slowed after you look away.")
    long[] lingerMillisByLevel = {5_000L, 7_000L, 10_000L};
    @ConfigDoc(value = "How many times a read creature's normal attack interval must pass between its landed hits, at levels 1, 2 and 3.", impact = "Higher values make its swings land later.")
    double[] intervalFactorByLevel = {1.5D, 1.75D, 2D};
    @ConfigDoc(value = "The share of its speed a read creature's shot keeps, at levels 1, 2 and 3.", impact = "Lower values make shots crawl more; the arrow's damage is raised to match.")
    double[] projectileSpeedByLevel = {0.7D, 0.6D, 0.5D};
    @ConfigDoc(value = "Most creatures slowed at once, at levels 1, 2 and 3.", impact = "Higher values slow more creatures in a crowd.")
    int[] maxMobsByLevel = {3, 4, 6};
    @ConfigDoc(value = "Share of the slowing that bosses get.", impact = "Higher values slow bosses more.")
    double bossShare = 0.5D;
    @ConfigDoc(value = "A creature's normal time between melee hits on you, in milliseconds.", impact = "The stretched interval is this times the level's factor.")
    long attackIntervalMillis = 1_000L;
    @ConfigDoc(value = "Damage a ravager's roar deals; a ravager hit this small or smaller is taken for the roar and never delayed.", impact = "Raise it if the roar reads as a swing on your difficulty.")
    double roarDamage = 6D;
    @ConfigDoc(value = "How far from the line to you a shot may be aimed, in degrees, to count as aimed at you.", impact = "Higher values slow shots that miss wide as well.")
    double aimDegrees = 25D;
    @ConfigDoc(value = "Farthest a shot's target can be for it to count as aimed at you, in blocks.", impact = "Higher values slow shots from farther away.")
    double aimRange = 64D;
    @ConfigDoc(value = "How long a landed hit is remembered, in milliseconds.", impact = "Lower values forget a creature's last hit sooner.")
    long forgetMillis = 10_000L;
  }
}
