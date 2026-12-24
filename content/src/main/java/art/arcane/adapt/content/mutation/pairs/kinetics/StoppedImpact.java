package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosStasis;
import art.arcane.adapt.content.adaptation.chronos.ChronosTime;
import art.arcane.adapt.content.adaptation.chronos.TemporalFreezeRegistry;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.PlatformFamily;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Kinetics leading Chronos, first ability: a landed mace smash stops time in the crater. Creatures around it hang
 * frozen, shots inside the radius stop, and the damage the frozen take is held back and lands all at once, raised,
 * when time resumes. Players are only slowed briefly and bosses only slowed.
 */
public final class StoppedImpact extends PairAbility<StoppedImpact.Config> {
  static final Id CUE = Id.adapt("kinetics/stopped_impact");
  static final Id CUE_THAW = Id.adapt("kinetics/stopped_impact_thaw");
  private static final Id MACE_SMASH = Id.minecraft("mace_smash");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id MAGIC = Id.minecraft("magic");
  private final Map<UUID, Hold> holds = new ConcurrentHashMap<>();
  private final Map<UUID, Zone> zones = new ConcurrentHashMap<>();
  private final ChronosStasis stasis = new ChronosStasis(this, () -> new ChronosStasis.Tuning(false,
      getConfig().slownessAmplifier, getConfig().jumpLockAmplifier, 20, 250L, 10, 400L, 0D, 0D, 0, -1));

  public StoppedImpact(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("powder_snow_bucket"));
    setInterval(50);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().freezeTicksByLevel, level) * 50D, 1), 2);
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 3);
  }

  @Override
  public void onTick() {
    stasis.tick();
    long now = AdaptApi.clock().tick();
    zones.values().removeIf((Zone zone) -> zone.until() <= now);
    for (Zone zone : zones.values()) {
      AdaptApi.scheduler().runAt(zone.center(), () -> slowBosses(zone));
    }
  }

  @Override
  public void unregister() {
    for (Hold hold : new ArrayList<>(holds.values())) {
      release(hold);
    }
    holds.clear();
    zones.clear();
    stasis.shutdown();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEntitiesEvent e) {
    TemporalFreezeRegistry.thaw(e);
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    PlayerRef player = e.player();
    stasis.quit(player);
    zones.remove(player.uuid());
    for (Hold hold : new ArrayList<>(holds.values())) {
      if (hold.owner().equals(player.uuid())) {
        release(hold);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityRemoveEvent e) {
    if (e.entity() instanceof ProjectileRef projectile) {
      stasis.forgetProjectile(projectile.uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityAttemptSmashAttackEvent e) {
    if (AdaptApi.platform().host().family() == PlatformFamily.BUKKIT) {
      return;
    }
    PlayerRef p = KineticsKit.smasher(e);
    if (p != null && getActiveLevel(p) > 0) {
      fire(p, e.target(), e.target().location(), false, e);
    }
  }

  /** Spigot posts no smash attempt, so a smash there is read from its mace_smash hit. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || AdaptApi.platform().host().family() != PlatformFamily.BUKKIT || !MACE_SMASH.equals(e.damageType())
        || e.damage() <= 0D || !(e.damager() instanceof PlayerRef p) || !(e.entity() instanceof LivingRef target)
        || !ItemKinds.isMace(p.inventory().mainHand()) || getActiveLevel(p) <= 0) {
      return;
    }
    fire(p, target, target.location(), false, e);
  }

  /** Takes every hit a frozen creature suffers after the smash that froze it; the thaw deals the sum. */
  @Handle(priority = EventPriority.HIGHEST)
  public void hold(EntityDamageEvent e) {
    Hold held = holds.isEmpty() || e.isCancelled() ? null : holds.get(e.entity().uuid());
    if (held != null && e.cause() != DamageCause.VOID && e.cause() != DamageCause.KILL
        && AdaptApi.clock().tick() > held.startTick()) {
      held.add(e.damage());
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Config c = getConfig();
    LivingRef struck = use.target();
    if (struck == null || !stasis.isAccepting()) {
      return Outcome.MISSED;
    }
    Loc center = struck.location();
    double radius = byLevel(c.radiusByLevel, use.level());
    int ticks = byLevel(c.freezeTicksByLevel, use.level());
    double bonus = byLevel(c.bonusByLevel, use.level());
    List<LivingRef> foes = KineticsKit.foes(this, p, center, radius, c.maxTargets);
    if (foes.isEmpty()) {
      return Outcome.MISSED;
    }
    long now = System.currentTimeMillis();
    ChronosStasis.StasisBubble bubble = stasis.open(p, center.add(0D, 1D, 0D), radius, now, now + ticks * 50L);
    long tick = AdaptApi.clock().tick();
    zones.put(p.uuid(), new Zone(center, radius, tick + ticks));
    for (LivingRef foe : foes) {
      if (foe instanceof PlayerRef) {
        foe.addEffect(EffectInstance.of(SLOWNESS, c.playerSlowTicks, c.playerSlowAmplifier));
      } else if (TargetRules.isBoss(foe)) {
        slow(foe, ticks);
      } else {
        freeze(p, foe, ticks, bonus, tick);
      }
    }
    if (bubble != null) {
      stasis.castFx(bubble);
    }
    HudStatus.cooldown(p, this, cooldownMillis(use.level()));
    cue(center, new FxCue(CUE, KineticsKit.args(this).number("radius", radius).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> fx.dustRing(radius, 28, 1.1F).sound(Sounds.BLOCK_NOTE_BLOCK_HAT, 0.8F, 0.7F));
    addStat(p, "kinetics.stopped-impact.smashes", 1);
    return Outcome.QUIET;
  }

  /** Stops one creature for {@code ticks} and starts its ledger; nothing when it is already held. */
  private void freeze(PlayerRef p, LivingRef foe, int ticks, double bonus, long tick) {
    if (holds.containsKey(foe.uuid())) {
      return;
    }
    TemporalFreezeRegistry.Lease lease = TemporalFreezeRegistry.acquire(foe);
    Hold hold = new Hold(p.uuid(), foe, lease, tick, bonus);
    holds.put(foe.uuid(), hold);
    foe.setAi(false);
    foe.setGravity(false);
    foe.setVelocity(Vec3.ZERO);
    TemporalFreezeRegistry.stamp(foe, lease);
    ChronosTime.freeze(foe, ticks);
    if (!AdaptApi.scheduler().runEntity(foe, () -> thaw(p, hold), ticks, () -> retire(hold))) {
      release(hold);
    }
  }

  private void thaw(PlayerRef p, Hold hold) {
    LivingRef foe = hold.foe();
    if (holds.get(foe.uuid()) != hold) {
      return;
    }
    release(hold);
    if (!foe.isValid() || foe.isDead()) {
      return;
    }
    double owed = hold.total() * (1D + hold.bonus());
    boolean pays = owed > 0D && p.isOnline() && canDamageTarget(p, foe);
    cue(foe.location(), new FxCue(CUE_THAW, KineticsKit.args(this).integer("hits", hold.hits())
            .number("height", foe.height()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p.isOnline() ? p : null,
        (FxEmitter fx) -> fx.sound(Sounds.BLOCK_NOTE_BLOCK_BASS, 0.9F, 0.5F));
    if (pays) {
      foe.damage(owed, MAGIC, p);
      addStat(p, "kinetics.stopped-impact.held-damage", owed);
    }
  }

  /** Lets the creature run again and drops its ledger. */
  private void release(Hold hold) {
    if (!holds.remove(hold.foe().uuid(), hold)) {
      return;
    }
    ChronosTime.release(hold.foe());
    TemporalFreezeRegistry.release(hold.foe(), hold.lease(), null);
  }

  private void retire(Hold hold) {
    holds.remove(hold.foe().uuid(), hold);
    TemporalFreezeRegistry.forget(hold.foe().uuid());
  }

  /** A boss is only slowed: the bubble's own stop is lifted again on the creatures of the zone that are bosses. */
  private void slowBosses(Zone zone) {
    for (EntityRef entity : zone.center().world().nearbyEntities(zone.center().position(), zone.radius(),
        zone.radius(), zone.radius())) {
      if (entity instanceof LivingRef living && !(living instanceof PlayerRef) && living.isValid()
          && TargetRules.isBoss(living)) {
        ChronosTime.release(living);
        living.addEffect(EffectInstance.of(SLOWNESS, getConfig().bossSlowTicks, getConfig().bossSlowAmplifier));
      }
    }
  }

  private void slow(LivingRef boss, int ticks) {
    boss.addEffect(EffectInstance.of(SLOWNESS, ticks, getConfig().bossSlowAmplifier));
  }

  private record Zone(Loc center, double radius, long until) {
  }

  private static final class Hold {
    private final UUID owner;
    private final LivingRef foe;
    private final TemporalFreezeRegistry.Lease lease;
    private final long startTick;
    private final double bonus;
    private double total;
    private int hits;

    private Hold(UUID owner, LivingRef foe, TemporalFreezeRegistry.Lease lease, long startTick, double bonus) {
      this.owner = owner;
      this.foe = foe;
      this.lease = lease;
      this.startTick = startTick;
      this.bonus = bonus;
    }

    UUID owner() {
      return owner;
    }

    LivingRef foe() {
      return foe;
    }

    TemporalFreezeRegistry.Lease lease() {
      return lease;
    }

    long startTick() {
      return startTick;
    }

    double bonus() {
      return bonus;
    }

    synchronized void add(double damage) {
      total += Math.max(0D, damage);
      hits++;
    }

    synchronized double total() {
      return total;
    }

    synchronized int hits() {
      return hits;
    }
  }

  @ConfigDescription("A landed mace smash freezes the creatures around it mid-air; the damage they take while frozen lands all at once, raised, at the thaw.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius of the freeze around the struck creature at levels 1, 2 and 3, in blocks.", impact = "Higher values catch more of the crowd and more shots.")
    double[] radiusByLevel = {4D, 5D, 6D};
    @ConfigDoc(value = "How long creatures stay frozen at levels 1, 2 and 3, in ticks.", impact = "Higher values leave longer to land hits before the thaw.")
    int[] freezeTicksByLevel = {20, 30, 40};
    @ConfigDoc(value = "Extra share of the held damage dealt at the thaw at levels 1, 2 and 3.", impact = "Higher values make the thaw hit harder.")
    double[] bonusByLevel = {0.2D, 0.3D, 0.4D};
    @ConfigDoc(value = "Most creatures one smash freezes, nearest first.", impact = "Higher values reach more of a crowd but cost more per smash.")
    int maxTargets = 16;
    @ConfigDoc(value = "Slowness amplifier players inside the radius get; 3 is Slowness IV.", impact = "Higher values slow players harder.")
    int playerSlowAmplifier = 3;
    @ConfigDoc(value = "How long players inside the radius stay slowed, in ticks.", impact = "Higher values hold players longer.")
    int playerSlowTicks = 10;
    @ConfigDoc(value = "Slowness amplifier bosses get instead of a freeze.", impact = "Higher values slow bosses harder.")
    int bossSlowAmplifier = 3;
    @ConfigDoc(value = "How long each refresh of a boss's slowness lasts, in ticks.", impact = "Higher values keep the slow on longer after leaving the radius.")
    int bossSlowTicks = 20;
    @ConfigDoc(value = "Slowness amplifier the bubble gives other creatures where ticks cannot be stopped.", impact = "Higher values hold them stiller.")
    int slownessAmplifier = 6;
    @ConfigDoc(value = "Jump lock on those creatures, from 0 (none) to -6 (no jumping).", impact = "More negative values stop jumping more.")
    int jumpLockAmplifier = -6;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
