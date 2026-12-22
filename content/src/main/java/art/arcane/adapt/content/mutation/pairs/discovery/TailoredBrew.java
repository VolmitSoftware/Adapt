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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.SpeciesBank;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Discovery leading Brewing, third ability: potions you throw hit the creatures you have studied one level harder and
 * longer, and always work the right way on them: Healing hurts undead, Harming never heals them, and Poison on a
 * poison-immune studied creature becomes Wither.
 */
public final class TailoredBrew extends PairAbility<TailoredBrew.Config> {
  private static final Id POISON = Id.minecraft("poison");
  private static final Id WITHER = Id.minecraft("wither");
  private static final Id MAGIC = Id.minecraft("magic");
  private static final Set<Id> SPIDERS = Set.of(Id.minecraft("spider"), Id.minecraft("cave_spider"));
  private static final Rgb CHALK = new Rgb(0xEE, 0xF2, 0xF4);
  private static final double CLOUD_SHARE = 0.25D;

  /** One brew landing: the studied creatures it reached, each with its intensity and the health it had before. */
  private record Landing(Loc at, List<EffectInstance> effects, Map<LivingRef, Double> hit, Map<LivingRef, Double> health,
                         boolean cloud) {
  }

  public TailoredBrew(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spider_eye"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "x" + Format.f(durationMultiplier(level), 2), 1);
    statLore(v, onOff(level >= getConfig().poisonSwapLevel), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(PotionSplashEvent e) {
    if (e.isCancelled() || !(e.potion().shooter() instanceof PlayerRef thrower) || getActiveLevel(thrower) <= 0) {
      return;
    }
    Map<LivingRef, Double> studied = new LinkedHashMap<>();
    for (Map.Entry<LivingRef, Double> entry : e.affected().entrySet()) {
      if (studied(thrower, entry.getKey())) {
        studied.put(entry.getKey(), entry.getValue());
      }
    }
    land(thrower, e.potion().location(), e.effects(), studied, false);
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(AreaEffectCloudApplyEvent e) {
    if (e.isCancelled() || !(e.source() instanceof PlayerRef thrower) || getActiveLevel(thrower) <= 0) {
      return;
    }
    List<EffectInstance> effects = new ArrayList<>(e.customEffects());
    if (e.basePotion() != null) {
      effects = Brews.effects(PotionContents.of(e.basePotion())
          .withCustomEffects(e.customEffects()));
    }
    Map<LivingRef, Double> studied = new LinkedHashMap<>();
    for (LivingRef target : e.affected()) {
      if (studied(thrower, target)) {
        studied.put(target, 1D);
      }
    }
    land(thrower, e.cloud().location(), effects, studied, true);
  }

  private boolean studied(PlayerRef thrower, LivingRef target) {
    return !(target instanceof PlayerRef) && !target.uuid().equals(thrower.uuid()) && SpeciesBank.has(thrower, target.type());
  }

  private void land(PlayerRef thrower, Loc at, List<EffectInstance> effects, Map<LivingRef, Double> studied, boolean cloud) {
    if (studied.isEmpty() || effects.isEmpty()) {
      return;
    }
    Map<LivingRef, Double> health = new LinkedHashMap<>();
    for (LivingRef target : studied.keySet()) {
      health.put(target, target.health());
    }
    fire(thrower, null, at, false, new Landing(at, effects, studied, health, cloud));
  }

  @Override
  public Outcome run(BlockUse use) {
    Landing landing = context(Landing.class);
    PlayerRef thrower = use.player();
    if (landing == null) {
      return Outcome.MISSED;
    }
    int level = use.level();
    boolean any = false;
    for (Map.Entry<LivingRef, Double> entry : landing.hit().entrySet()) {
      LivingRef target = entry.getKey();
      if (!TargetRules.harmable(this, thrower, target)) {
        continue;
      }
      double intensity = entry.getValue();
      double before = landing.health().get(target);
      AdaptApi.scheduler().runEntity(target, () -> tailor(thrower, target, landing, intensity, before, level), 1);
      any = true;
    }
    if (!any) {
      return Outcome.MISSED;
    }
    Rgb tint = tint(landing.effects());
    cue(landing.at(), new FxCue(DiscoveryDeclarations.CUE_TAILORED_BREW, FxArgs.builder().color("tint", tint)
        .number("radius", getConfig().ringRadius).build()), FxPriority.COMBAT, FxKind.AESTHETIC, thrower,
        (FxEmitter fx) -> fx.dustRing(CHALK, getConfig().ringRadius, 24, 1.0F));
    return Outcome.QUIET;
  }

  /** The correction that follows the vanilla splash on one studied creature. */
  private void tailor(PlayerRef thrower, LivingRef target, Landing landing, double intensity, double before, int level) {
    if (!target.isValid() || target.isDead()) {
      return;
    }
    boolean undead = target.has(EntityTrait.UNDEAD);
    double multiplier = durationMultiplier(level) * (landing.cloud() ? CLOUD_SHARE : intensity);
    for (EffectInstance effect : landing.effects()) {
      Id type = effect.type();
      if (Brews.instant(type)) {
        instant(thrower, target, effect, intensity, before, undead);
      } else if (Brews.harmful(type)) {
        EffectInstance stronger = stronger(effect, multiplier);
        if (POISON.equals(type) && (undead || SPIDERS.contains(target.type())) && level >= getConfig().poisonSwapLevel) {
          stronger = EffectInstance.of(WITHER, stronger.durationTicks(), stronger.amplifier())
              .withAmbient(effect.ambient()).withParticles(effect.particles()).withIcon(effect.icon());
        }
        target.addEffect(stronger);
      }
    }
    cue(target, new FxCue(DiscoveryDeclarations.CUE_TAILORED_BREW, FxArgs.builder().color("tint", darker(tint(landing.effects())))
        .number("radius", 0D).build()), FxPriority.COMBAT, FxKind.AESTHETIC, thrower,
        (FxEmitter fx) -> fx.particle(Particles.dust(darker(tint(landing.effects())), 1.0F), 4, 0D, target.height() * 0.5D, 0D, 0.25D, 0D));
  }

  /** Healing hurts the undead, Harming never heals them, and Harming on any studied creature lands one level higher. */
  private void instant(PlayerRef thrower, LivingRef target, EffectInstance effect, double intensity, double before,
                       boolean undead) {
    boolean harming = Brews.INSTANT_DAMAGE.equals(effect.type());
    boolean healing = Brews.INSTANT_HEALTH.equals(effect.type());
    if (!harming && !(healing && undead)) {
      return;
    }
    int bonus = Math.min(getConfig().maxAmplifier, effect.amplifier() + getConfig().amplifierBonus);
    double base = 6D * (1 << Math.min(4, effect.amplifier())) * intensity;
    double wanted = 6D * (1 << Math.min(4, bonus)) * intensity;
    if (harming && undead && target.health() > before) {
      target.setHealth(Math.min(before, target.maxHealth()));
      target.damage(wanted, MAGIC, thrower);
    } else {
      target.damage(Math.max(0D, wanted - base), MAGIC, thrower);
    }
  }

  private EffectInstance stronger(EffectInstance effect, double multiplier) {
    int ticks = Math.max(1, (int) Math.round(effect.durationTicks() * multiplier));
    return EffectInstance.of(effect.type(), ticks, Math.min(getConfig().maxAmplifier, effect.amplifier() + getConfig().amplifierBonus))
        .withAmbient(effect.ambient()).withParticles(effect.particles()).withIcon(effect.icon());
  }

  /** The colour of the brew's first effect, or chalk when it names none. */
  static Rgb tint(List<EffectInstance> effects) {
    return effects.isEmpty() ? CHALK : Brews.harmful(effects.getFirst().type()) ? new Rgb(0x6B, 0x3F, 0x8C) : new Rgb(0xCD, 0x5C, 0xAB);
  }

  private static Rgb darker(Rgb color) {
    return new Rgb((int) (color.red() * 0.6D), (int) (color.green() * 0.6D), (int) (color.blue() * 0.6D));
  }

  double durationMultiplier(int level) {
    return Math.max(1D, byLevel(getConfig().durationMultiplierByLevel, level));
  }

  @ConfigDescription("Potions you throw hit the creatures you have studied one level harder and longer, and work the right way on them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How much longer harmful effects last on studied creatures at levels 1, 2 and 3.", impact = "Higher values lengthen the effects.")
    double[] durationMultiplierByLevel = {1.5D, 1.75D, 2D};
    @ConfigDoc(value = "Levels added to a harmful effect on a studied creature.", impact = "Higher values hit harder.")
    int amplifierBonus = 1;
    @ConfigDoc(value = "Highest strength a tailored effect reaches; 2 is level III.", impact = "Higher values allow stronger effects.")
    int maxAmplifier = 2;
    @ConfigDoc(value = "The ability level from which Poison turns to Wither on poison-immune studied creatures.", impact = "Lower values swap sooner.")
    int poisonSwapLevel = 3;
    @ConfigDoc(value = "Radius of the chalk ring at the impact, in blocks.", impact = "Larger rings read from farther away.")
    double ringRadius = 2.5D;
  }
}
