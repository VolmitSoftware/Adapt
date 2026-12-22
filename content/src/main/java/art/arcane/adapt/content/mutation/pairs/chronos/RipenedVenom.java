package art.arcane.adapt.content.mutation.pairs.chronos;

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
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.brewing.upgraded.WitchsShelf;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Brewing, third ability: Poison and Wither you put on mobs by splash, cloud, tipped arrow, Witch's
 * Shelf or Steeped Bomb run their whole course within a second or two and can kill. Poison on a mob that cannot be
 * poisoned is applied as Wither instead. Players are never touched; bosses burst slower and are never converted.
 */
public final class RipenedVenom extends PairAbility<RipenedVenom.Config> {
  public static final Id CUE = Id.adapt("chronos/ripened_venom");
  static final Id POISON = Id.minecraft("poison");
  static final Id WITHER = Id.minecraft("wither");
  private static final Id TIPPED_ARROW = Id.minecraft("tipped_arrow");
  private static final Id MAGIC = Id.minecraft("magic");
  private static final Id WITHER_DAMAGE = Id.minecraft("wither");
  private static final Id SCULK_BREAK = Id.minecraft("block.sculk.break");
  private static final Rgb VENOM = new Rgb(78, 147, 49);
  private static final Rgb ROT = new Rgb(53, 42, 39);

  private final Map<String, Long> bursting = new ConcurrentHashMap<>();
  private final Subscription steeps;

  public RipenedVenom(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fermented_spider_eye"));
    WitchsShelf.onApply(getId(), this::shelfApplied);
    steeps = SteepedBomb.onDose((PlayerRef owner, LivingRef target, EffectInstance effect) -> dose(owner, target, effect));
  }

  @Override
  public void unregister() {
    steeps.cancel();
    bursting.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().burstTicksByLevel, level) * 50L, 1), 1);
    statLore(v, "+" + Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 2);
  }

  /** One dose of the owner's Poison or Wither reaching a mob. */
  private record Dose(LivingRef target, Id type, int amplifier, int durationTicks, boolean ripened) {
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    if (e.isCancelled() || !(e.potion().shooter() instanceof PlayerRef owner) || getActiveLevel(owner) <= 0) {
      return;
    }
    for (Map.Entry<LivingRef, Double> hit : e.affected().entrySet()) {
      if (hit.getValue() > 0D) {
        doseAll(owner, hit.getKey(), e.effects(), hit.getValue());
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(AreaEffectCloudApplyEvent e) {
    if (e.isCancelled() || !(e.source() instanceof PlayerRef owner) || getActiveLevel(owner) <= 0) {
      return;
    }
    List<EffectInstance> effects = new ArrayList<>(e.customEffects());
    if (e.basePotion() != null) {
      effects.addAll(AdaptApi.platform().host().registries().potionEffects(e.basePotion()));
    }
    for (LivingRef target : e.affected()) {
      doseAll(owner, target, effects, getConfig().cloudDurationShare);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    ProjectileRef arrow = e.projectile();
    if (e.isCancelled() || !(e.hitEntity() instanceof LivingRef target) || !(arrow.shooter() instanceof PlayerRef owner)
        || arrow.item() == null || !TIPPED_ARROW.equals(arrow.item().type()) || getActiveLevel(owner) <= 0) {
      return;
    }
    doseAll(owner, target, Brews.effects(arrow.item()), getConfig().arrowDurationShare);
  }

  private void shelfApplied(PlayerRef owner, LivingRef target) {
    if (!isEnabled() || getActiveLevel(owner) <= 0) {
      return;
    }
    for (Id type : List.of(POISON, WITHER)) {
      EffectInstance running = target.effect(type);
      if (running != null) {
        dose(owner, target, running);
      }
    }
  }

  private void doseAll(PlayerRef owner, LivingRef target, List<EffectInstance> effects, double share) {
    for (EffectInstance effect : effects) {
      if (POISON.equals(effect.type()) || WITHER.equals(effect.type())) {
        dose(owner, target, EffectInstance.of(effect.type(), (int) Math.round(effect.durationTicks() * share),
            effect.amplifier()));
      }
    }
  }

  /** Bursts one dose of the owner's Poison or Wither on {@code target}, ripening Poison the mob would refuse. */
  void dose(PlayerRef owner, LivingRef target, EffectInstance effect) {
    if (target instanceof PlayerRef || target.isDead() || effect.isInfinite() || effect.durationTicks() <= 0
        || getActiveLevel(owner) <= 0 || immune(target)) {
      return;
    }
    boolean boss = TargetRules.isBoss(target);
    boolean ripened = POISON.equals(effect.type()) && refusesPoison(target);
    if (ripened && boss) {
      return;
    }
    Id type = ripened ? WITHER : effect.type();
    long tick = AdaptApi.clock().tick();
    String key = target.uuid() + "/" + type;
    bursting.values().removeIf((Long at) -> at < tick);
    Long last = bursting.put(key, tick);
    if (last != null && last == tick) {
      return;
    }
    if (!canPVE(owner, target.location()) || !TargetRules.harmable(this, owner, target)) {
      return;
    }
    fire(owner, target, target.location(), false, new Dose(target, type, effect.amplifier(), effect.durationTicks(), ripened));
  }

  @Override
  public Outcome run(BlockUse use) {
    Dose dose = context(Dose.class);
    if (dose == null) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    LivingRef target = dose.target();
    double total = courseDamage(dose.type(), dose.amplifier(), dose.durationTicks())
        * (1D + byLevel(getConfig().bonusByLevel, use.level()));
    if (total <= 0D) {
      return Outcome.MISSED;
    }
    int ticks = TargetRules.isBoss(target) ? getConfig().bossBurstTicks : byLevel(getConfig().burstTicksByLevel, use.level());
    int slice = Math.max(1, getConfig().burstSliceTicks);
    int strikes = Math.max(1, ticks / slice);
    double each = total / strikes;
    Id damageType = POISON.equals(dose.type()) ? MAGIC : WITHER_DAMAGE;
    AdaptApi.scheduler().runEntity(target, () -> {
      target.removeEffect(POISON.equals(dose.type()) ? POISON : WITHER);
      if (dose.ripened()) {
        target.removeEffect(POISON);
        target.addEffect(EffectInstance.of(WITHER, ticks, dose.amplifier()));
      }
    }, 1L);
    for (int strike = 1; strike <= strikes; strike++) {
      AdaptApi.scheduler().runEntity(target, () -> {
        if (target.isValid() && !target.isDead()) {
          AbilityDamage.dealAs(target, each, damageType, owner);
        }
      }, 1L + (long) strike * slice);
    }
    fx(owner, target, dose.ripened() || WITHER.equals(dose.type()));
    addStat(owner, "chronos.ripened-venom.damage", total);
    return Outcome.QUIET;
  }

  /** The damage a Poison or Wither effect deals over its whole duration, at vanilla's tick rates. */
  static double courseDamage(Id type, int amplifier, int durationTicks) {
    int base = POISON.equals(type) ? 25 : 40;
    int interval = Math.max(1, base >> Math.max(0, amplifier));
    return Math.max(0, durationTicks) / interval;
  }

  /** A short green-to-black spiral rises off the mob with a dry crackle. */
  private void fx(PlayerRef owner, LivingRef target, boolean wither) {
    FxArgs args = FxArgs.builder().flag("wither", wither).number("height", target.height())
        .color("from", VENOM).color("to", ROT).build();
    cue(target, new FxCue(CUE, args), FxPriority.COMBAT, FxKind.AESTHETIC, owner, (FxEmitter fx) -> fx
        .particle(Particles.dust(wither ? ROT : VENOM, 0.8F), 6, 0D, target.height() * 0.5D, 0D, 0.25D, 0D)
        .particle(Particles.dust(SkillMaterial.CHRONOS_SAND, 0.5F), 2, 0D, target.height() * 0.6D, 0D, 0.2D, 0D)
        .sound(SCULK_BREAK, 0.6F, 0.7F));
  }

  /** Wither skeletons and the Wither shrug off both. */
  private boolean immune(LivingRef target) {
    return "minecraft".equals(target.type().namespace()) && getConfig().unaffectedTypes.contains(target.type().path());
  }

  private boolean refusesPoison(LivingRef target) {
    return target.has(EntityTrait.UNDEAD) || ("minecraft".equals(target.type().namespace())
        && getConfig().poisonImmuneTypes.contains(target.type().path()));
  }

  @ConfigDescription("Your Poison and Wither on mobs run their whole course in moments and can kill; Poison a mob refuses becomes Wither.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks a dose's whole course is dealt over at levels 1, 2 and 3.", impact = "Lower values land the damage faster.")
    int[] burstTicksByLevel = {40, 30, 20};
    @ConfigDoc(value = "Extra damage on top of the whole course at levels 1, 2 and 3.", impact = "Higher values make each dose deal more.")
    double[] bonusByLevel = {0D, 0.25D, 0.5D};
    @ConfigDoc(value = "Ticks a boss takes the whole course over.", impact = "Lower values burst bosses faster.")
    int bossBurstTicks = 80;
    @ConfigDoc(value = "Ticks between the strikes of one burst.", impact = "Lower values split the burst into more, smaller strikes.")
    int burstSliceTicks = 5;
    @ConfigDoc(value = "Share of a cloud potion's length one cloud round gives, as vanilla clouds do.", impact = "Higher values make cloud doses deal more.")
    double cloudDurationShare = 0.25D;
    @ConfigDoc(value = "Share of a potion's length a tipped arrow gives, as vanilla arrows do.", impact = "Higher values make arrow doses deal more.")
    double arrowDurationShare = 0.125D;
    @ConfigDoc(value = "Mobs that cannot be poisoned besides the undead, so your Poison reaches them as Wither.", impact = "Add a mob to ripen your Poison on it.")
    List<String> poisonImmuneTypes = new ArrayList<>(List.of("spider", "cave_spider"));
    @ConfigDoc(value = "Mobs your Poison and Wither never burst on.", impact = "Add a mob to leave it to vanilla.")
    List<String> unaffectedTypes = new ArrayList<>(List.of("wither_skeleton", "wither"));
  }
}
