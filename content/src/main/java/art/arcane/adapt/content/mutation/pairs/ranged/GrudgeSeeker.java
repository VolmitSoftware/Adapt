package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.SeekTrail;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Blocking, third ability: every shot your shield stops loads a grudge against its shooter. Your next
 * arrow, from at least a half draw, seeks the latest shooter and hits harder for each shot it blocked. A player shooter
 * is never seeked and counts for fewer grudges.
 */
public final class GrudgeSeeker extends PairAbility<GrudgeSeeker.Config> {
  private static final double MILLIS_PER_TICK = 50D;
  private static final SeekTrail.Colors CRIMSON = new SeekTrail.Colors(SkillMaterial.HUNTER_BLOOD, SkillMaterial.TRAGOUL_BLOOD);
  private static final ProjectileMemo<Charge> CHARGES = ProjectileMemo.create();
  private final Map<UUID, Grudges> grudges = playerState();
  private final SeekingArrows seekers = new SeekingArrows();
  private Subscription blocks = Subscription.NONE;

  public GrudgeSeeker(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone_torch"));
    setInterval(50);
  }

  @Override
  protected void onRuntimeActivated() {
    blocks = MirrorGuard.onBlocked(this::blocked);
  }

  @Override
  public void unregister() {
    blocks.cancel();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().bonusPerGrudgeByLevel, level), 0), 1);
    statLore(v, Integer.toString(byLevel(getConfig().maxGrudgesByLevel, level)), 2);
    statLore(v, Format.duration(getConfig().windowMillis, 0), 3);
    statLore(v, Format.f(getConfig().range, 0), 4);
  }

  @Override
  public boolean hasTickDemand() {
    return !seekers.isEmpty();
  }

  @Override
  public void onTick() {
    seekers.steer();
  }

  private void blocked(PlayerRef player, EntityDamageByEntityEvent hit) {
    int level = getActiveLevel(player);
    if (level <= 0 || !usable() || !(hit.damager() instanceof ProjectileRef shot)
        || !(shot.shooter() instanceof LivingRef shooter) || shooter.uuid().equals(player.uuid())) {
      return;
    }
    int cap = shooter instanceof PlayerRef ? getConfig().playerGrudgeCap : byLevel(getConfig().maxGrudgesByLevel, level);
    long now = AdaptApi.clock().tick();
    Grudges mine = grudges.computeIfAbsent(player.uuid(), (UUID id) -> new Grudges());
    mine.add(shooter, cap, now, ticks());
    addStat(player, "ranged.grudge-seeker.grudges-loaded", 1);
    Loc shield = FxAnchors.shield(player, Hand.OFF_HAND);
    cue(shield, new FxCue(RangedPairCues.GRUDGE_MARK, FxArgs.builder()
            .vector("direction", player.location().direction()).number("count", mine.count(shooter.uuid())).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.particle(Particles.ANGRY_VILLAGER, 2, 0, 0, 0, 0.1D, 0.02D));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    Grudges mine = player == null ? null : grudges.get(player.uuid());
    if (mine == null || e.force() < getConfig().minForce || getActiveLevel(player) <= 0) {
      return;
    }
    Entry latest = mine.latest(AdaptApi.clock().tick(), ticks());
    if (latest == null) {
      return;
    }
    fire(player, latest.shooter(), player.location(), false, new Shot(ArrowShots.arrow(e), latest));
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Charge charge = CHARGES.get(e.damager());
    if (charge == null || !charge.target().equals(e.entity().uuid())) {
      return;
    }
    CHARGES.remove(e.damager());
    e.setDamage(e.damage() * charge.multiplier());
  }

  @Override
  public Outcome run(BlockUse use) {
    Shot shot = context(Shot.class);
    if (shot == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    LivingRef target = shot.entry().shooter();
    double range = getConfig().range;
    if (!target.isValid() || target.isDead() || !target.world().uid().equals(player.world().uid())
        || target.location().distanceSquared(player.location()) > range * range || !canDamageTarget(player, target)) {
      return Outcome.MISSED;
    }
    int level = use.level();
    double multiplier = 1D + byLevel(getConfig().bonusPerGrudgeByLevel, level) * shot.entry().count();
    CHARGES.set(shot.arrow(), new Charge(target.uuid(), multiplier));
    grudges.get(player.uuid()).spend(target.uuid());
    boolean seeks = !(target instanceof PlayerRef) || getConfig().seekPlayers;
    if (seeks) {
      seekers.track(shot.arrow(), target, Math.toRadians(getConfig().turnDegreesPerTick), getConfig().seekTicks, range, this,
          ParticleSpec.dust(SkillMaterial.HUNTER_BLOOD, 0.8F), CRIMSON);
    }
    addStat(player, "ranged.grudge-seeker.grudge-shots", 1);
    cue(FxAnchors.hand(player, Hand.MAIN_HAND), new FxCue(RangedPairCues.GRUDGE_SEEKER, FxArgs.builder()
            .vector("direction", player.eyeLocation().direction()).number("count", shot.entry().count())
            .flag("seeks", seeks).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.ANGRY_VILLAGER, 3, 0.3D));
    return Outcome.QUIET;
  }

  private long ticks() {
    return Math.round(getConfig().windowMillis / MILLIS_PER_TICK);
  }

  /** A shooter, the shots of it the shield stopped and the tick of the last one. */
  private record Entry(LivingRef shooter, int count, long last) {
  }

  /** The shot about to leave and the grudge it spends. */
  private record Shot(ProjectileRef arrow, Entry entry) {
  }

  /** What a grudge arrow carries: who it was loaded against and the damage it multiplies. */
  private record Charge(UUID target, double multiplier) {
  }

  /** One player's grudges, by shooter, and which shooter blocked last. */
  private static final class Grudges {
    private final Map<UUID, Entry> byShooter = new ConcurrentHashMap<>();
    private volatile UUID latest;

    void add(LivingRef shooter, int cap, long now, long window) {
      byShooter.values().removeIf((Entry entry) -> now - entry.last() > window || !entry.shooter().isValid());
      byShooter.compute(shooter.uuid(),
          (UUID id, Entry old) -> new Entry(shooter, Math.min(cap, old == null ? 1 : old.count() + 1), now));
      latest = shooter.uuid();
    }

    int count(UUID shooter) {
      Entry entry = byShooter.get(shooter);
      return entry == null ? 0 : entry.count();
    }

    Entry latest(long now, long window) {
      Entry entry = latest == null ? null : byShooter.get(latest);
      if (entry == null || now - entry.last() > window) {
        return null;
      }
      return entry;
    }

    void spend(UUID shooter) {
      byShooter.remove(shooter);
      if (shooter.equals(latest)) {
        latest = null;
      }
    }
  }

  @ConfigDescription("Shots your shield blocks build a grudge. Your next arrow, from at least a half draw, seeks the latest shooter and hits harder for each shot blocked.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Extra damage of the grudge arrow for each blocked shot, at levels 1, 2 and 3.", impact = "Higher values make the answer hit harder.")
    double[] bonusPerGrudgeByLevel = {0.2D, 0.3D, 0.4D};
    @ConfigDoc(value = "Most blocked shots from one shooter that count, at levels 1, 2 and 3.", impact = "Higher values let a long volley build a bigger answer.")
    int[] maxGrudgesByLevel = {3, 4, 5};
    @ConfigDoc(value = "Most blocked shots from a player that count at any level.", impact = "Higher values let a duel build a bigger answer.")
    int playerGrudgeCap = 2;
    @ConfigDoc(value = "Whether the grudge arrow also turns toward a player shooter.", impact = "On makes the answer hard to dodge in a duel.")
    boolean seekPlayers = false;
    @ConfigDoc(value = "Least draw the answering shot needs, from 0 to 1. 0.5 is half a draw.", impact = "Higher values ask for a longer draw.")
    double minForce = 0.5D;
    @ConfigDoc(value = "Milliseconds after the last blocked shot in which a grudge can still be answered.", impact = "Higher values leave more time to answer.")
    long windowMillis = 10_000L;
    @ConfigDoc(value = "Blocks within which the arrow keeps seeking the shooter.", impact = "Higher values seek farther targets.")
    double range = 48D;
    @ConfigDoc(value = "Largest turn of the arrow per tick, in degrees.", impact = "Higher values make tighter turns.")
    double turnDegreesPerTick = 12D;
    @ConfigDoc(value = "Ticks the arrow keeps seeking after it leaves the bow.", impact = "Higher values seek for longer flights.")
    int seekTicks = 60;
  }
}
