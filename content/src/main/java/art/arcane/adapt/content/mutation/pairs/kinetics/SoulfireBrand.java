package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation.MeleeContext;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.PlatformFamily;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Kinetics leading Nether, second ability: a running spear hit or a landed mace smash brands the target with soul fire,
 * which burns fire-immune creatures too. Your mace and spear hit burning targets harder.
 */
public final class SoulfireBrand extends PairAbility<SoulfireBrand.Config> {
  static final Id CUE = Id.adapt("kinetics/soulfire_brand");
  private static final Id MACE_SMASH = Id.minecraft("mace_smash");
  private static final Set<Id> IMMUNE = Set.of(Id.minecraft("blaze"), Id.minecraft("magma_cube"),
      Id.minecraft("wither_skeleton"), Id.minecraft("ghast"), Id.minecraft("strider"), Id.minecraft("zoglin"));
  private final Map<UUID, KineticsKit.Run> runs = playerState();
  private final Map<UUID, Long> fresh = new ConcurrentHashMap<>();

  public SoulfireBrand(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("soul_campfire"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().burnTicksByLevel, level) * 50D, 0), 1);
    statLore(v, Format.f(byLevel(getConfig().soulDamageByLevel, level), 1), 2);
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    if (getActiveLevel(p) <= 0) {
      return;
    }
    KineticsKit.track(runs, e);
    if (p.ticksLived() % getConfig().trailPeriodTicks == 0 && ItemKinds.isSpear(p.inventory().mainHand())
        && KineticsKit.speed(runs, p) >= getConfig().minSpeed) {
      cue(p.eyeLocation().add(p.location().direction().multiply(1.2D)),
          new FxCue(CUE, KineticsKit.args(this).integer("phase", 0).build()), FxPriority.TRAIL, FxKind.AESTHETIC, p,
          (FxEmitter fx) -> { });
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    runs.remove(e.player().uuid());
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

  /** The bonus on a burning target, then the brand of a running spear hit, or of a Bukkit mace smash. */
  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, (ItemRef item) -> ItemKinds.isSpear(item) || ItemKinds.isMace(item));
    if (combat == null) {
      return;
    }
    PlayerRef p = combat.attacker();
    LivingRef target = combat.target();
    long now = AdaptApi.clock().tick();
    Long branded = fresh.get(target.uuid());
    if (NetherBurn.burningOrSeared(target) && (branded == null || branded != now)) {
      double bonus = byLevel(getConfig().bonusByLevel, combat.level());
      e.setDamage(e.damage() * (1D + (target instanceof PlayerRef ? Math.min(bonus, getConfig().playerBonusCap) : bonus)));
    }
    boolean spear = ItemKinds.isSpear(p.inventory().mainHand());
    boolean smash = AdaptApi.platform().host().family() == PlatformFamily.BUKKIT && MACE_SMASH.equals(e.damageType())
        && ItemKinds.isMace(p.inventory().mainHand());
    if ((spear && KineticsKit.speed(runs, p) >= getConfig().minSpeed) || smash) {
      fire(p, target, target.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    PlayerRef p = use.player();
    if (target == null || target.isDead()) {
      return Outcome.MISSED;
    }
    int level = use.level();
    int ticks = byLevel(getConfig().burnTicksByLevel, level);
    boolean soul = !(target instanceof PlayerRef) && (target.fireImmune() || IMMUNE.contains(target.type()));
    long now = AdaptApi.clock().tick();
    fresh.values().removeIf((Long tick) -> tick < now);
    if (!NetherBurn.burningOrSeared(target)) {
      fresh.put(target.uuid(), now);
    }
    if (soul) {
      if (!NetherBurn.sear(this, target, byLevel(getConfig().soulDamageByLevel, level), ticks, p)) {
        return Outcome.MISSED;
      }
    } else {
      target.setFireTicks(Math.max(target.fireTicks(), ticks));
      NetherBurn.markIgnited(target, p);
    }
    Loc chest = target.location().add(0D, target.height() * 0.5D, 0D);
    cue(chest, new FxCue(CUE, KineticsKit.args(this).integer("phase", 1).integer("ticks", ticks).flag("soul", soul)
        .number("height", target.height()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
        .particle(Particles.SOUL_FIRE_FLAME, 8, 0D, 0D, 0D, 0.3D, 0.03D)
        .sound(Id.minecraft("item.firecharge.use"), 0.7F, 0.8F));
    return Outcome.QUIET;
  }

  @ConfigDescription("Running spear hits and mace smashes brand the target with soul fire that burns even fire-immune creatures. Your mace and spear hit burning targets harder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the brand burns at levels 1, 2 and 3, in ticks.", impact = "Higher values burn the target longer.")
    int[] burnTicksByLevel = {80, 120, 160};
    @ConfigDoc(value = "Soul burn damage each second on fire-immune creatures at levels 1, 2 and 3.", impact = "Higher values hurt fire-immune creatures more.")
    double[] soulDamageByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Extra damage your mace and spear deal to a burning target at levels 1, 2 and 3, as a fraction.", impact = "Higher values make hits on burning targets land harder.")
    double[] bonusByLevel = {0.2D, 0.3D, 0.4D};
    @ConfigDoc(value = "Most extra damage against a burning player, as a fraction.", impact = "Higher values let the bonus reach players fully.")
    double playerBonusCap = 0.15D;
    @ConfigDoc(value = "Least run speed for a spear hit to brand, in blocks per tick; as Charge Lance counts it.", impact = "Higher values need a faster run.")
    double minSpeed = 0.18D;
    @ConfigDoc(value = "Ticks between the flame trail draws on the spear tip while running.", impact = "Lower values draw a denser trail.")
    int trailPeriodTicks = 4;
  }
}
