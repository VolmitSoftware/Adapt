package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismBoonFood;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryHippo;
import art.arcane.adapt.content.adaptation.herbalism.blocks.HerbalismFuel;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.PlatformFamily;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Kinetics leading Herbalism, first ability: a landed mace smash spends seeds or produce to root the creatures around
 * it in thorns. Rooted creatures bleed, take more from the smasher's mace and spear, and feed the smasher when they die
 * in the roots.
 */
public final class BrambleCrater extends PairAbility<BrambleCrater.Config> {
  static final Id CUE = Id.adapt("kinetics/bramble_crater");
  static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id MACE_SMASH = Id.minecraft("mace_smash");
  private static final Id BUSH = Id.minecraft("sweet_berry_bush");
  private static final Id ROOTS = Id.minecraft("mangrove_roots");
  private static final Vec3 BASE = new Vec3(0.5D, 0D, 0.5D);
  private static final double RIG_REACH = 32D;
  private static final int GROW_TICKS = 4;
  private static final int WITHER_TICKS = 6;
  private final Map<UUID, Snare> snares = new ConcurrentHashMap<>();

  public BrambleCrater(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sweet_berries"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().rootTicksByLevel, level) * 50D, 1), 2);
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

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Loc center = use.center();
    List<LivingRef> foes = KineticsKit.foes(this, p, center, byLevel(getConfig().radiusByLevel, use.level()),
        getConfig().maxTargets);
    int paid = pay(p, foes.size());
    if (paid <= 0) {
      return Outcome.MISSED;
    }
    int rootTicks = byLevel(getConfig().rootTicksByLevel, use.level());
    long until = AdaptApi.clock().tick() + rootTicks;
    snares.values().removeIf((Snare snare) -> snare.until() <= AdaptApi.clock().tick());
    for (int i = 0; i < paid; i++) {
      LivingRef foe = foes.get(i);
      int held = snare(p, foe, rootTicks, until, byLevel(getConfig().bonusByLevel, use.level()));
      thorns(p, foe, held, i < Signature.ACCENT_CAP);
    }
    HudStatus.cooldown(p, this, cooldownMillis(use.level()));
    return Outcome.QUIET;
  }

  /** Takes one Fuel per foe, as many foes as the player can pay for; the count paid. */
  private int pay(PlayerRef p, int foes) {
    for (int count = foes; count > 0; count--) {
      if (HerbalismFuel.take(p, this, count)) {
        return count;
      }
    }
    return 0;
  }

  /** Roots a creature, or slows a player or one the roots cannot hold; the ticks the thorns show. */
  private int snare(PlayerRef p, LivingRef foe, int rootTicks, long until, double bonus) {
    if (foe instanceof PlayerRef) {
      foe.addEffect(EffectInstance.of(SLOWNESS, getConfig().playerSlowTicks, getConfig().slowAmplifier));
      return getConfig().playerSlowTicks;
    }
    if (TargetRules.isBoss(foe) || !Roots.apply(this, foe, rootTicks, p, getConfig().thornDamagePerSecond)) {
      foe.addEffect(EffectInstance.of(SLOWNESS, rootTicks, getConfig().slowAmplifier));
      return rootTicks;
    }
    snares.put(foe.uuid(), new Snare(p.uuid(), until, bonus));
    return rootTicks;
  }

  /**
   * Bukkit servers score the smash from its mace_smash hit, since Spigot posts no smash attempt. The smasher's mace and
   * spear hit a creature their roots hold harder.
   */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof LivingRef target) || !(e.damager() instanceof PlayerRef p)) {
      return;
    }
    if (AdaptApi.platform().host().family() == PlatformFamily.BUKKIT && MACE_SMASH.equals(e.damageType())
        && e.damage() > 0D && ItemKinds.isMace(p.inventory().mainHand()) && getActiveLevel(p) > 0) {
      fire(p, target, target.location(), false, e);
    }
    Snare snare = live(target.uuid());
    if (snare != null && snare.owner().equals(p.uuid()) && Roots.rooted(target) && KineticsKit.holdsMaceOrSpear(p)) {
      e.setDamage(e.damage() * (1D + snare.bonus()));
    }
  }

  /** A natural creature that dies in the roots feeds the smasher. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    Snare snare = live(victim.uuid());
    snares.remove(victim.uuid());
    PlayerRef owner = snare == null ? null : AdaptApi.platform().host().player(snare.owner());
    if (owner == null || !owner.isOnline() || victim instanceof PlayerRef || getActiveLevel(owner) <= 0
        || Mutations.farmed(owner, victim)) {
      return;
    }
    HerbalismHungryHippo.feed(owner, getConfig().feedFood, getConfig().feedSaturation);
    HerbalismBoonFood.restored(owner, getConfig().feedFood);
  }

  private Snare live(UUID target) {
    Snare snare = snares.get(target);
    return snare != null && snare.until() > AdaptApi.clock().tick() ? snare : null;
  }

  /** Vines burst from the ground at the foe's feet and wrap its legs for {@code ticks}, then wither. */
  private void thorns(PlayerRef p, LivingRef foe, int ticks, boolean voiced) {
    Loc feet = foe.location();
    double height = foe.height();
    double width = foe.width();
    cue(feet, new FxCue(CUE, KineticsKit.args(this).integer("ticks", ticks).number("height", height)
            .number("width", width).flag("voice", voiced).build()), FxPriority.COMBAT, FxKind.FUNCTIONAL, p,
        (FxEmitter fx) -> {
          fx.particle(Particles.dust(SkillMaterial.HERBALISM_LEAF, 0.8F), 4, 0D, 0.3D, 0D, width * 0.5D, 0D);
          fx.particle(Particles.dust(SkillMaterial.KINETICS_IMPACT, 0.7F), 2, 0D, 0.05D, 0D, width * 0.6D, 0D);
          if (voiced) {
            fx.sound(Id.minecraft("block.sweet_berry_bush.place"), 0.6F, 0.9F)
                .sound(Id.minecraft("block.rooted_dirt.break"), 0.5F, 0.8F);
          }
        });
    DisplayRig rig = DisplayRig.open(this, feet, RIG_REACH, ticks + 2, FxKind.FUNCTIONAL, p, DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    double legs = Math.max(0.4D, height * 0.45D);
    double wrap = Math.max(0.5D, width * 1.3D);
    BlockDisplayRef bush = rig.block(BUSH, part(-wrap * 0.5D, wrap, 0.05D), null);
    BlockDisplayRef roots = rig.block(ROOTS, part(-wrap * 0.55D, wrap * 1.1D, 0.02D), null);
    rig.reveal();
    rig.later(1, () -> {
      pose(rig, bush, part(-wrap * 0.5D, wrap, legs), GROW_TICKS);
      pose(rig, roots, part(-wrap * 0.55D, wrap * 1.1D, 0.2D), GROW_TICKS);
    });
    rig.later(Math.max(GROW_TICKS + 1, ticks - WITHER_TICKS), () -> {
      pose(rig, bush, part(-wrap * 0.5D, wrap, 0.02D), WITHER_TICKS);
      pose(rig, roots, part(-wrap * 0.55D, wrap * 1.1D, 0.01D), WITHER_TICKS);
    });
  }

  private static void pose(DisplayRig rig, BlockDisplayRef part, Transform pose, int ticks) {
    if (part != null) {
      rig.pose(part, pose, ticks);
    }
  }

  /** A block {@code size} wide and {@code tall} high standing on the ground, its corner at {@code offset} on x and z. */
  private static Transform part(double offset, double size, double tall) {
    return DisplayRig.pinned(new Vec3(offset, 0D, offset), Quat.IDENTITY, new Vec3(size, tall, size), BASE);
  }

  /** A root this ability holds: whose it is, the server tick it ends and the extra damage it lets through. */
  private record Snare(UUID owner, long until, double bonus) {
  }

  @ConfigDescription("A landed mace smash spends seeds or produce to root the creatures around it in thorns: they bleed, take more from your mace and spear, and feed you when they die in the roots.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach of the roots around the smashed creature at levels 1, 2 and 3, in blocks.", impact = "Higher values snare more of a pack.")
    double[] radiusByLevel = {4D, 5D, 6D};
    @ConfigDoc(value = "How long a creature stays rooted at levels 1, 2 and 3, in ticks.", impact = "Higher values hold the pack longer.")
    int[] rootTicksByLevel = {30, 40, 50};
    @ConfigDoc(value = "Extra damage your mace and spear deal to a rooted creature at levels 1, 2 and 3, as a fraction.", impact = "Higher values make follow-up hits land harder.")
    double[] bonusByLevel = {0.2D, 0.25D, 0.3D};
    @ConfigDoc(value = "Most creatures one smash roots; each costs one seed or crop.", impact = "Higher values snare bigger packs.")
    int maxTargets = 8;
    @ConfigDoc(value = "Thorn damage each second to a rooted creature.", impact = "Higher values make the roots deadlier.")
    double thornDamagePerSecond = 1D;
    @ConfigDoc(value = "Slowness on a player caught in the thorns, in ticks; players are never rooted.", impact = "Higher values slow players longer.")
    int playerSlowTicks = 20;
    @ConfigDoc(value = "Slowness amplifier on players and bosses, which are slowed instead of rooted.", impact = "Higher values slow them more.")
    int slowAmplifier = 1;
    @ConfigDoc(value = "Hunger restored when a natural creature dies in your roots.", impact = "Higher values feed you more per kill.")
    int feedFood = 1;
    @ConfigDoc(value = "Saturation restored when a natural creature dies in your roots.", impact = "Higher values feed you more per kill.")
    double feedSaturation = 1D;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 6_000L, 6_000L};
    }
  }
}
