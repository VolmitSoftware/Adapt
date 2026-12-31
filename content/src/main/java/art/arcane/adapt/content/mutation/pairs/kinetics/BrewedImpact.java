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
import art.arcane.adapt.content.adaptation.kinetics.KineticsChargeLance;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.platform.PlatformFamily;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Kinetics leading Brewing, first ability: every level of every beneficial effect on you adds damage to a mace smash or
 * a spear hit, Swiftness counts toward Charge Lance's spear bonus, and Jump Boost adds height to mace smashes.
 */
public final class BrewedImpact extends PairAbility<BrewedImpact.Config> {
  static final Id CUE_BURST = Id.adapt("kinetics/brewed_burst");
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id JUMP_BOOST = Id.minecraft("jump_boost");
  private static final Id MACE_SMASH = Id.minecraft("mace_smash");
  private static final Id DENSITY = Id.minecraft("density");
  private static final int TINTS = 3;
  private final Set<EntityDamageByEntityEvent> handled = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
  private final Map<UUID, Long> smashes = playerState();

  public BrewedImpact(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sugar"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().perLevelByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().capByLevel, level), 0), 2);
    statLore(v, Format.f(byLevel(getConfig().blocksPerJumpLevelByLevel, level), 0), 3);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef p) || !(e.entity() instanceof LivingRef target)
        || getActiveLevel(p) <= 0) {
      return;
    }
    Hit hit = hit(e, p, target);
    if (hit != null && handled.add(e)) {
      fire(p, target, target.location(), false, hit);
    }
  }

  /** Mod loaders score a smash before its hit; Paper names it in the hit's damage type and posts the attempt after. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityAttemptSmashAttackEvent e) {
    if (AdaptApi.platform().host().family() == PlatformFamily.BUKKIT) {
      return;
    }
    PlayerRef p = KineticsKit.smasher(e);
    if (p == null || getActiveLevel(p) <= 0) {
      return;
    }
    smashes.put(p.uuid(), AdaptApi.clock().tick());
    if (p.hasEffect(JUMP_BOOST)) {
      fire(p, e.target(), p.location(), false, e);
    }
  }

  private @Nullable Hit hit(EntityDamageByEntityEvent e, PlayerRef p, LivingRef target) {
    boolean bukkit = AdaptApi.platform().host().family() == PlatformFamily.BUKKIT;
    if (bukkit && MACE_SMASH.equals(e.damageType())) {
      return e.damage() > 0D && ItemKinds.isMace(p.inventory().mainHand()) ? new Hit(e, Kind.BUKKIT_SMASH, p.fallDistance()) : null;
    }
    Long marked = smashes.get(p.uuid());
    if (!bukkit && marked != null && AdaptApi.clock().tick() - marked <= 1L && e.cause() == DamageCause.ENTITY_ATTACK
        && ItemKinds.isMace(p.inventory().mainHand())) {
      smashes.remove(p.uuid());
      return new Hit(e, Kind.SMASH, p.fallDistance());
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSpear);
    return combat == null ? null : new Hit(e, Kind.SPEAR, 0D);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Hit hit = context(Hit.class);
    if (hit != null) {
      return strike(p, use.level(), hit);
    }
    EffectInstance jump = p.effect(JUMP_BOOST);
    if (context(EntityAttemptSmashAttackEvent.class) == null || jump == null) {
      return Outcome.MISSED;
    }
    p.setFallDistance((float) (p.fallDistance() + extraFall(jump, use.level())));
    burst(p, p.location().add(0D, 0.2D, 0D), Vec3.UP);
    return Outcome.INSTANT;
  }

  private Outcome strike(PlayerRef p, int level, Hit hit) {
    Config c = getConfig();
    EntityDamageByEntityEvent damage = hit.damage();
    double base = damage.damage();
    double changed = base;
    EffectInstance jump = p.effect(JUMP_BOOST);
    if (hit.kind() == Kind.BUKKIT_SMASH && jump != null) {
      double extra = extraFall(jump, level);
      changed += smashBonus(hit.fall() + extra) - smashBonus(hit.fall());
      changed += 0.5D * p.inventory().mainHand().enchantmentLevel(DENSITY) * extra;
    }
    EffectInstance speed = p.effect(SPEED);
    if (hit.kind() == Kind.SPEAR && speed != null && KineticsKit.learned(KineticsChargeLance.ID, p) > 0) {
      double extraSpeed = c.sprintSpeed * c.swiftnessPerLevel * (speed.amplifier() + 1) * byLevel(c.swiftnessShareByLevel, level);
      changed *= 1D + KineticsChargeLance.chargeBonus(extraSpeed, 0D, c.speedFactor, c.bonusCap);
    }
    changed *= 1D + bonus(p.effects(), byLevel(c.perLevelByLevel, level), byLevel(c.capByLevel, level));
    if (changed <= base) {
      return Outcome.MISSED;
    }
    damage.setDamage(changed);
    Loc at = damage.entity().location().add(0D, damage.entity().height() * 0.5D, 0D);
    Vec3 along = hit.kind() == Kind.SPEAR ? p.location().direction().withY(0D) : Vec3.UP;
    burst(p, hit.kind() == Kind.SPEAR ? at : p.location().add(0D, 0.2D, 0D), along);
    return Outcome.INSTANT;
  }

  /**
   * The damage share the beneficial effects in {@code effects} add: {@code perLevel} for each level (Strength II is 2),
   * at most {@code cap}. An ambient or endless effect, as a beacon gives, counts at most once in total: only the
   * highest one is added.
   */
  static double bonus(Collection<EffectInstance> effects, double perLevel, double cap) {
    return Math.min(cap, perLevel * levels(effects));
  }

  static int levels(Collection<EffectInstance> effects) {
    int brewed = 0;
    int standing = 0;
    for (EffectInstance effect : effects) {
      if (!Brews.beneficial(effect.type()) || Brews.instant(effect.type()) || (!effect.isInfinite() && effect.durationTicks() <= 0)) {
        continue;
      }
      if (effect.ambient() || effect.isInfinite()) {
        standing = Math.max(standing, effect.amplifier() + 1);
      } else {
        brewed += effect.amplifier() + 1;
      }
    }
    return brewed + standing;
  }

  private double extraFall(EffectInstance jump, int level) {
    return (jump.amplifier() + 1) * byLevel(getConfig().blocksPerJumpLevelByLevel, level);
  }

  private static double smashBonus(double fall) {
    return 4D * Math.min(fall, 3D) + 2D * Math.max(0D, Math.min(fall, 8D) - 3D) + Math.max(0D, fall - 8D);
  }

  private enum Kind {
    SMASH, BUKKIT_SMASH, SPEAR
  }

  private record Hit(EntityDamageByEntityEvent damage, Kind kind, double fall) {
  }

  /** The distinct colors of the player's beneficial effects, strongest first, at most three. */
  private static List<Rgb> tints(PlayerRef p) {
    List<EffectInstance> helpful = new ArrayList<>();
    for (EffectInstance effect : p.effects()) {
      if (Brews.beneficial(effect.type()) && !Brews.instant(effect.type())) {
        helpful.add(effect);
      }
    }
    helpful.sort(Comparator.comparingInt(EffectInstance::amplifier).reversed());
    List<Rgb> tints = new ArrayList<>();
    for (EffectInstance effect : helpful) {
      Rgb color = BrewFx.color(effect.type());
      if (!tints.contains(color) && tints.size() < TINTS) {
        tints.add(color);
      }
    }
    return tints;
  }

  private void burst(PlayerRef p, Loc at, Vec3 direction) {
    List<Rgb> tints = tints(p);
    Rgb first = tints.isEmpty() ? BrewFx.color(List.of()) : tints.get(0);
    Rgb second = tints.size() > 1 ? tints.get(1) : first;
    Rgb third = tints.size() > 2 ? tints.get(2) : second;
    cue(at, new FxCue(CUE_BURST, KineticsKit.args(this).color("tint", first).color("tint2", second).color("tint3", third)
            .vector("direction", direction).entity("owner", p.uuid()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> fx.particle(BrewFx.swirl(first), 6, 0D, 0D, 0D, 0.4D, 0.1D)
            .particle(BrewFx.swirl(second), 6, 0D, 0D, 0D, 0.4D, 0.1D)
            .particle(Particles.WITCH, 3, 0D, 0.2D, 0D, 0.3D, 0.02D)
            .sound(Id.minecraft("entity.splash_potion.break"), 0.5F, 1.3F));
  }

  @ConfigDescription("Every level of every beneficial effect on you adds damage to a mace smash or spear hit. Swiftness counts toward Charge Lance's spear bonus, and Jump Boost adds height to your mace smashes.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage added per level of a beneficial effect at levels 1, 2 and 3, as a share (Strength II is two levels).", impact = "Higher values make every brew hit harder.")
    double[] perLevelByLevel = {0.06D, 0.09D, 0.12D};
    @ConfigDoc(value = "Most damage the effects add at levels 1, 2 and 3, as a share.", impact = "Higher values let a long brew stack hit much harder.")
    double[] capByLevel = {0.36D, 0.54D, 0.72D};
    @ConfigDoc(value = "Share of Swiftness speed Charge Lance counts at levels 1, 2 and 3.", impact = "Higher values make Swiftness hit harder.")
    double[] swiftnessShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Smash height added per Jump Boost level at levels 1, 2 and 3, in blocks.", impact = "Higher values make Jump Boost smashes hit harder.")
    int[] blocksPerJumpLevelByLevel = {1, 2, 3};
    @ConfigDoc(value = "Sprint speed Swiftness builds on, in blocks per tick.", impact = "Higher values count Swiftness as faster.")
    double sprintSpeed = 0.28D;
    @ConfigDoc(value = "Speed each Swiftness level adds, as a share.", impact = "Matches vanilla Swiftness at 0.2.")
    double swiftnessPerLevel = 0.2D;
    @ConfigDoc(value = "Speed bonus per block per tick, as Charge Lance counts it.", impact = "Higher values make speed worth more.")
    double speedFactor = 2D;
    @ConfigDoc(value = "Most bonus from Swiftness, as a share of damage.", impact = "Higher values allow harder Swiftness hits.")
    double bonusCap = 0.5D;
  }
}
