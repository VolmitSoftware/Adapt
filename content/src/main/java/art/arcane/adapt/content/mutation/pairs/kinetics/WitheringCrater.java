package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.PlatformFamily;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityRegainHealthEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Kinetics leading Nether, first ability: a landed mace smash withers every creature around it and leaves the crater
 * withering what walks in. Withering creatures take more from the smasher's mace and spear and cannot heal.
 */
public final class WitheringCrater extends PairAbility<WitheringCrater.Config> {
  static final Id CUE = Id.adapt("kinetics/withering_crater");
  static final Id WITHER = Id.minecraft("wither");
  private static final Id MACE_SMASH = Id.minecraft("mace_smash");
  private static final Set<Id> IMMUNE = Set.of(Id.minecraft("wither_skeleton"), Id.minecraft("wither"));
  private final Map<UUID, Crater> craters = playerState();
  private final Map<UUID, Mark> marks = new ConcurrentHashMap<>();

  public WitheringCrater(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wither_rose"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().zoneTicksByLevel, level) * 50D, 0), 2);
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityAttemptSmashAttackEvent e) {
    if (AdaptApi.platform().host().family() == PlatformFamily.BUKKIT) {
      return;
    }
    PlayerRef p = KineticsKit.smasher(e);
    if (p == null || getActiveLevel(p) <= 0) {
      return;
    }
    fire(p, e.target(), e.target().location(), false, e);
  }

  /** Bukkit servers post no smash attempt, so the mace_smash hit stands in; withering creatures take the bonus. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof LivingRef target) || !(e.damager() instanceof PlayerRef p)) {
      return;
    }
    if (AdaptApi.platform().host().family() == PlatformFamily.BUKKIT && MACE_SMASH.equals(e.damageType())
        && e.damage() > 0D && ItemKinds.isMace(p.inventory().mainHand()) && getActiveLevel(p) > 0) {
      fire(p, target, target.location(), false, e);
    }
    Mark mark = live(target);
    if (mark != null && mark.owner().equals(p.uuid()) && KineticsKit.holdsMaceOrSpear(p)
        && getActiveLevel(p) > 0) {
      e.setDamage(e.damage() * (1D + mark.bonus()));
    }
  }

  /** A creature this crater withers cannot heal; players keep their regeneration. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityRegainHealthEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof LivingRef target) || target instanceof PlayerRef) {
      return;
    }
    if (live(target) != null) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    marks.remove(e.entity().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Loc center = use.center();
    int level = use.level();
    double radius = byLevel(getConfig().radiusByLevel, level);
    int zoneTicks = byLevel(getConfig().zoneTicksByLevel, level);
    double bonus = byLevel(getConfig().bonusByLevel, level);
    Crater crater = new Crater(p.uuid(), center, radius, AdaptApi.clock().tick() + zoneTicks, bonus,
        ConcurrentHashMap.newKeySet(), ConcurrentHashMap.newKeySet());
    Crater old = craters.put(p.uuid(), crater);
    if (old != null) {
      old.end();
    }
    for (LivingRef foe : foes(p, center, radius)) {
      if (wither(p, foe, byLevel(getConfig().ticksByLevel, level), getConfig().playerTicks, bonus)) {
        crater.inside().add(foe.uuid());
        crater.hit().add(foe.uuid());
      }
    }
    crater.handle = AdaptApi.scheduler().repeatAt(center, () -> pulse(crater), getConfig().zonePeriodTicks,
        getConfig().zonePeriodTicks);
    marks.values().removeIf((Mark mark) -> mark.until() <= AdaptApi.clock().tick());
    cue(center, new FxCue(CUE, KineticsKit.args(this).number("radius", radius).integer("ticks", zoneTicks).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .particle(Particles.SOUL, 6, 0D, 0.3D, 0D, radius * 0.4D, 0.02D)
            .particle(Particles.LARGE_SMOKE, 6, 0D, 0.2D, 0D, radius * 0.4D, 0.01D)
            .sound(Id.minecraft("entity.wither_skeleton.ambient"), 0.8F, 0.7F));
    return Outcome.QUIET;
  }

  /** The crater's timed area check: anything newly inside withers, a player once per crater. */
  private void pulse(Crater crater) {
    PlayerRef owner = AdaptApi.platform().host().player(crater.owner());
    if (owner == null || !owner.isOnline() || AdaptApi.clock().tick() >= crater.until() || getActiveLevel(owner) <= 0) {
      crater.end();
      craters.remove(crater.owner(), crater);
      return;
    }
    Set<UUID> present = ConcurrentHashMap.newKeySet();
    for (LivingRef foe : foes(owner, crater.center(), crater.radius())) {
      present.add(foe.uuid());
      boolean newcomer = crater.inside().add(foe.uuid());
      if (!newcomer || IMMUNE.contains(foe.type())) {
        continue;
      }
      if (foe instanceof PlayerRef && !crater.hit().add(foe.uuid())) {
        continue;
      }
      wither(owner, foe, getConfig().zoneTicks, getConfig().zonePlayerTicks, crater.bonus());
    }
    crater.inside().retainAll(present);
  }

  private List<LivingRef> foes(PlayerRef p, Loc center, double radius) {
    List<LivingRef> found = KineticsKit.foes(this, p, center, radius, getConfig().maxTargets);
    found.removeIf((LivingRef foe) -> !TargetRules.harmable(this, p, foe));
    return found;
  }

  /** Withers a creature (Wither II) or a player (Wither I) and tags it for the bonus; false when it is immune. */
  private boolean wither(PlayerRef p, LivingRef foe, int mobTicks, int playerTicks, double bonus) {
    if (IMMUNE.contains(foe.type()) || foe.isDead()) {
      return false;
    }
    boolean player = foe instanceof PlayerRef;
    int ticks = player ? playerTicks : mobTicks;
    int amplifier = player ? getConfig().playerAmplifier : getConfig().amplifier;
    if (!foe.addEffect(EffectInstance.of(WITHER, ticks, amplifier))) {
      return false;
    }
    marks.put(foe.uuid(), new Mark(p.uuid(), AdaptApi.clock().tick() + ticks, bonus));
    return true;
  }

  /** The tag on a creature that is withering now, else null. */
  private Mark live(LivingRef target) {
    Mark mark = marks.get(target.uuid());
    if (mark == null) {
      return null;
    }
    if (mark.until() <= AdaptApi.clock().tick() || !target.hasEffect(WITHER)) {
      marks.remove(target.uuid(), mark);
      return null;
    }
    return mark;
  }

  /** A wither this ability put on a creature: whose it is, the tick it ends and the extra damage it lets through. */
  private record Mark(UUID owner, long until, double bonus) {
  }

  /** The smoulder one smash leaves: its place, reach, end tick, who is inside and which players it already withered. */
  private static final class Crater {
    private final UUID owner;
    private final Loc center;
    private final double radius;
    private final long until;
    private final double bonus;
    private final Set<UUID> inside;
    private final Set<UUID> hit;
    private volatile TaskHandle handle;

    private Crater(UUID owner, Loc center, double radius, long until, double bonus, Set<UUID> inside, Set<UUID> hit) {
      this.owner = owner;
      this.center = center;
      this.radius = radius;
      this.until = until;
      this.bonus = bonus;
      this.inside = inside;
      this.hit = hit;
    }

    private UUID owner() {
      return owner;
    }

    private Loc center() {
      return center;
    }

    private double radius() {
      return radius;
    }

    private long until() {
      return until;
    }

    private double bonus() {
      return bonus;
    }

    private Set<UUID> inside() {
      return inside;
    }

    private Set<UUID> hit() {
      return hit;
    }

    private void end() {
      TaskHandle task = handle;
      if (task != null) {
        task.cancel();
      }
    }
  }

  @ConfigDescription("A landed mace smash withers the creatures around it and leaves the crater withering anything that walks in. Withering creatures take more from your mace and spear and cannot heal.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach of the wither around the smash at levels 1, 2 and 3, in blocks.", impact = "Higher values wither more of a pack.")
    double[] radiusByLevel = {4D, 5D, 6D};
    @ConfigDoc(value = "How long the smash withers a creature at levels 1, 2 and 3, in ticks.", impact = "Higher values wither them longer.")
    int[] ticksByLevel = {80, 100, 120};
    @ConfigDoc(value = "How long the crater keeps withering what enters at levels 1, 2 and 3, in ticks.", impact = "Higher values hold the doorway longer.")
    int[] zoneTicksByLevel = {60, 80, 100};
    @ConfigDoc(value = "Extra damage your mace and spear deal to a withering creature at levels 1, 2 and 3, as a fraction.", impact = "Higher values make follow-up hits land harder.")
    double[] bonusByLevel = {0.2D, 0.25D, 0.3D};
    @ConfigDoc(value = "How long the smash withers a player, in ticks.", impact = "Higher values wither players longer.")
    int playerTicks = 60;
    @ConfigDoc(value = "Wither amplifier on creatures; 1 is Wither II.", impact = "Higher values deal more damage over time.")
    int amplifier = 1;
    @ConfigDoc(value = "Wither amplifier on players; 0 is Wither I.", impact = "Higher values deal more damage over time to players.")
    int playerAmplifier = 0;
    @ConfigDoc(value = "How long a creature that walks into the crater withers, in ticks.", impact = "Higher values wither the crossers longer.")
    int zoneTicks = 60;
    @ConfigDoc(value = "How long a player that walks into the crater withers, once per crater, in ticks.", impact = "Higher values wither crossing players longer.")
    int zonePlayerTicks = 40;
    @ConfigDoc(value = "Ticks between the crater's area checks.", impact = "Lower values catch crossers sooner and cost more.")
    int zonePeriodTicks = 10;
    @ConfigDoc(value = "Most creatures one smash withers.", impact = "Higher values wither bigger crowds.")
    int maxTargets = 32;
  }
}
