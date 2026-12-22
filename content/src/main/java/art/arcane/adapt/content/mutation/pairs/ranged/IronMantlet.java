package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Golemancy, second ability: your golems near a line of fire step into it and take the arrow meant for
 * you at a reduced share, and your own arrows hit harder while a golem stands ahead of you on the line to the target.
 */
public final class IronMantlet extends PairAbility<IronMantlet.Config> {
  private static final double MILLIS_PER_TICK = 50D;
  private static final int RATE_LIMIT = 256;
  private static final double MID = 0.5D;
  /** The tick each golem may next take an arrow. */
  private final Map<UUID, Long> golemReady = new ConcurrentHashMap<>();
  /** The tick each protected player may next have a player's arrow taken. */
  private final Map<UUID, Long> playerReady = playerState();

  public IronMantlet(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_ingot"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().reductionByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().interceptMillisByLevel, level), 1), 2);
    statLore(v, Format.pc(byLevel(getConfig().damageBonusByLevel, level), 0), 3);
  }

  @Handle(priority = EventPriority.LOW)
  public void on(ProjectileHitEvent e) {
    if (e.isCancelled() || !(e.hitEntity() instanceof PlayerRef player) || getActiveLevel(player) <= 0
        || !ShotFilter.projectile(getConfig().interceptProjectiles, e.projectile())) {
      return;
    }
    ProjectileRef arrow = e.projectile();
    EntityRef shooter = arrow.shooter();
    if (shooter != null && (shooter.uuid().equals(player.uuid()) || OwnedGolems.ownedBy(shooter, player.uuid()))) {
      return;
    }
    long now = AdaptApi.clock().tick();
    boolean byPlayer = shooter instanceof PlayerRef;
    if (byPlayer && now < playerReady.getOrDefault(player.uuid(), 0L)) {
      return;
    }
    Vec3 body = mid(player);
    Vec3 origin = shooter != null ? mid(shooter) : body.subtract(arrow.velocity().normalize().multiply(getConfig().unknownShooterBlocks));
    MobRef golem = cover(player, origin, body, now);
    if (golem != null) {
      fire(player, shooter, golem.location(), false, new Intercept(e, golem, origin, body));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().projectiles);
    if (player == null || getActiveLevel(player) <= 0 || !(e.entity() instanceof LivingRef victim)
        || OwnedGolems.ownedBy(victim, player.uuid()) || !canDamageTarget(player, victim)
        || !golemAhead(player, victim)) {
      return;
    }
    fire(player, victim, victim.location(), false, new Behind(e));
  }

  @Override
  public Outcome run(BlockUse use) {
    Intercept intercept = context(Intercept.class);
    if (intercept != null) {
      return intercept(use, intercept);
    }
    Behind behind = context(Behind.class);
    if (behind == null) {
      return Outcome.MISSED;
    }
    EntityDamageByEntityEvent hit = behind.hit();
    hit.setDamage(hit.damage() * (1D + byLevel(getConfig().damageBonusByLevel, use.level())));
    addStat(use.player(), "ranged.iron-mantlet.covered-shots", 1);
    return Outcome.QUIET;
  }

  private Outcome intercept(BlockUse use, Intercept intercept) {
    PlayerRef player = use.player();
    ProjectileHitEvent e = intercept.hit();
    ProjectileRef arrow = e.projectile();
    MobRef golem = intercept.golem();
    long now = AdaptApi.clock().tick();
    long rest = byLevel(getConfig().interceptMillisByLevel, use.level());
    EntityRef shooter = arrow.shooter();
    if (golemReady.size() > RATE_LIMIT) {
      golemReady.values().removeIf((Long ready) -> ready <= now);
    }
    golemReady.put(golem.uuid(), now + ticks(rest));
    if (shooter instanceof PlayerRef) {
      playerReady.put(player.uuid(), now + ticks(getConfig().playerInterceptMillis));
      HudStatus.cooldown(player, this, getConfig().playerInterceptMillis);
    }
    Vec3 line = intercept.body().subtract(intercept.origin());
    Vec3 flight = line.lengthSquared() < 1.0E-6D ? arrow.velocity() : line;
    lunge(golem, intercept.origin(), intercept.body());
    double share = 1D - byLevel(getConfig().reductionByLevel, use.level());
    double struck = Math.max(getConfig().leastDamage, arrow.velocity().length() * arrow.damage()) * share;
    e.setCancelled(true);
    arrow.remove();
    AbilityDamage.deal(golem, struck, shooter != null ? shooter : arrow);
    addStat(player, "ranged.iron-mantlet.intercepts", 1);
    cue(golem.location().add(0D, golem.height() * MID, 0D),
        new FxCue(RangedPairCues.IRON_MANTLET, FxArgs.builder().vector("direction", flight.normalize()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.CRIT, 6, 0.3D)
            .sound(Id.minecraft("entity.iron_golem.hurt"), 0.7F, 1.4F));
    return Outcome.QUIET;
  }

  /** The nearest ready golem of {@code player} within reach of the segment, or null. */
  private MobRef cover(PlayerRef player, Vec3 origin, Vec3 body, long now) {
    MobRef best = null;
    double bestReach = Double.MAX_VALUE;
    for (MobRef golem : OwnedGolems.near(player, getConfig().searchBlocks)) {
      double reach = mid(golem).distanceToSegment(origin, body);
      if (reach <= getConfig().coverBlocks && reach < bestReach && now >= golemReady.getOrDefault(golem.uuid(), 0L)) {
        best = golem;
        bestReach = reach;
      }
    }
    return best;
  }

  private void lunge(MobRef golem, Vec3 origin, Vec3 body) {
    Vec3 centre = mid(golem);
    Vec3 toLine = centre.nearestOnSegment(origin, body).subtract(centre).withY(0D);
    if (toLine.lengthSquared() < 1.0E-4D) {
      return;
    }
    golem.setVelocity(toLine.normalize().multiply(getConfig().lungeSpeed).withY(getConfig().lungeLift));
  }

  /** Whether a golem stands within reach of {@code player}, nearer the victim than the player, near the line to it. */
  private boolean golemAhead(PlayerRef player, LivingRef victim) {
    Vec3 from = mid(player);
    Vec3 to = mid(victim);
    double gap = from.distanceSquared(to);
    for (MobRef golem : OwnedGolems.near(player, getConfig().behindRangeBlocks)) {
      Vec3 centre = mid(golem);
      if (centre.distanceSquared(to) < gap && centre.distanceToSegment(from, to) <= getConfig().behindLineBlocks) {
        return true;
      }
    }
    return false;
  }

  private static Vec3 mid(EntityRef entity) {
    Loc at = entity.location();
    return at.position().add(0D, entity.height() * MID, 0D);
  }

  private static long ticks(long millis) {
    return Math.max(1L, Math.round(millis / MILLIS_PER_TICK));
  }

  private record Intercept(ProjectileHitEvent hit, MobRef golem, Vec3 origin, Vec3 body) {
  }

  private record Behind(EntityDamageByEntityEvent hit) {
  }

  @ConfigDescription("Your golems near a line of fire step into it and take the arrows meant for you at a reduced share, and your arrows hit harder past a golem.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = "Only listed projectiles aimed at you can be taken by a golem; explosions and potions always get through.")
    List<String> interceptProjectiles = new ArrayList<>(ShotFilter.ARROWS);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Share of the arrow's damage the golem is spared, at levels 1, 2 and 3.", impact = "Higher values make the golem take less from each arrow.")
    double[] reductionByLevel = {0.5D, 0.65D, 0.8D};
    @ConfigDoc(value = "Milliseconds before the same golem can take another arrow, at levels 1, 2 and 3.", impact = "Lower values let one golem cover you through a volley.")
    long[] interceptMillisByLevel = {2_000L, 1_500L, 1_000L};
    @ConfigDoc(value = "Milliseconds after a golem takes a player's arrow before another player arrow is taken for you, however many golems you have.", impact = "Higher values leave you open to the second shot of a duel.")
    long playerInterceptMillis = 2_000L;
    @ConfigDoc(value = "Extra damage of your arrows with a golem ahead of you on the line to the target, at levels 1, 2 and 3.", impact = "Higher values reward fighting from behind your golems.")
    double[] damageBonusByLevel = {0.15D, 0.2D, 0.25D};
    @ConfigDoc(value = "Blocks from you within which golems are looked at for cover.", impact = "Higher values find golems that must run farther to step in.")
    double searchBlocks = 12D;
    @ConfigDoc(value = "Blocks from the line between shooter and you within which a golem steps in.", impact = "Higher values cover you from golems standing wider of the line.")
    double coverBlocks = 3D;
    @ConfigDoc(value = "Blocks a golem is pushed toward the line each tick of its lunge, as speed.", impact = "Higher values throw the golem across faster.")
    double lungeSpeed = 0.6D;
    @ConfigDoc(value = "Upward speed of the lunge.", impact = "Higher values hop the golem as it steps in.")
    double lungeLift = 0.2D;
    @ConfigDoc(value = "Damage a taken arrow counts for at the least, before the reduction.", impact = "Higher values stop slow arrows costing the golem next to nothing.")
    double leastDamage = 2D;
    @ConfigDoc(value = "Blocks behind an arrow with no known shooter that the shot is taken to come from.", impact = "Higher values widen the line used for such arrows.")
    double unknownShooterBlocks = 16D;
    @ConfigDoc(value = "Blocks from you within which a golem ahead of you adds to your arrows.", impact = "Higher values count golems standing farther out.")
    double behindRangeBlocks = 4D;
    @ConfigDoc(value = "Blocks from the line to your target within which a golem ahead of you adds to your arrows.", impact = "Higher values count golems standing wider of the line.")
    double behindLineBlocks = 2D;
  }
}
