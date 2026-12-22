package art.arcane.adapt.content.mutation.pairs.brewing;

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
import art.arcane.adapt.content.adaptation.brewing.BrewingDoses;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClods;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Brewing leading Excavation, third ability: with a harmful brew of yours as the active dose, every Clod Hurler dig
 * throws at more hostiles in sight, and every clod that lands bursts as a small splash of that brew, drawing an eighth
 * of a dose per clod. The extra clods are Clod Hurler's display copies, so the dug block still drops once.
 */
public final class Mudslinger extends PairAbility<Mudslinger.Config> {
  private static final Id SPLASH_BREAK = Id.minecraft("entity.splash_potion.break");
  private static final double QUARTER = 0.25D;

  public Mudslinger(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("clay_ball"));
    requires(ExcavationClodHurler.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    ExcavationClods.route(getClass().getName(), this::struck);
    ExcavationClodHurler.contributeTargets(getId(), this::extraTargets);
  }

  @Override
  public void unregister() {
    ExcavationClods.route(getClass().getName(), (ExcavationClods.Strike strike) -> {
    });
    ExcavationClodHurler.contributeTargets(getId(), (PlayerRef player) -> 0);
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().targetsByLevel, level)), 1);
    statLore(v, Format.f(byLevel(getConfig().burstByLevel, level), 1), 2);
  }

  /** Clods past the first that a dig throws while the player carries a harmful brew of theirs as the active dose. */
  int extraTargets(PlayerRef player) {
    if (!isEnabled()) {
      return 0;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || harmfulDose(player) == null) {
      return 0;
    }
    return Math.max(0, byLevel(getConfig().targetsByLevel, level) - 1);
  }

  void struck(ExcavationClods.Strike strike) {
    PlayerRef owner = strike.owner();
    if (isEnabled() && getActiveLevel(owner) > 0) {
      fire(owner, strike.target(), strike.impact(), false, strike);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ExcavationClods.Strike strike = context(ExcavationClods.Strike.class);
    PlayerRef player = use.player();
    BrewingDoses.Dose dose = strike == null ? null : harmfulDose(player);
    if (dose == null) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    double length = byLevel(c.lengthByLevel, use.level());
    List<EffectInstance> effects = new ArrayList<>(dose.effects().size());
    for (EffectInstance effect : dose.effects()) {
      effects.add(Brews.instant(effect.type()) || effect.isInfinite() ? effect : Brews.stretched(effect, length));
    }
    double radius = byLevel(c.burstByLevel, use.level());
    Rgb color = BrewFx.color(effects);
    Brews.burst(this, player, strike.impact(), radius, effects, false);
    BrewingDoses.spend(player, dose, usesPerQuarter());
    cue(player, strike.impact(), radius, color);
    return Outcome.QUIET;
  }

  /** The active dose when it is a harmful brew the player made: Bandolier active slot, else off hand, else hotbar. */
  private static BrewingDoses.@Nullable Dose harmfulDose(PlayerRef player) {
    BrewingDoses.Dose dose = BrewingDoses.find(player, Brews::anyHarmful);
    return dose != null && Brews.brewedBy(dose.bottle(), player) ? dose : null;
  }

  private int usesPerQuarter() {
    return Math.max(1, (int) Math.round(QUARTER / getConfig().dosePerClod));
  }

  private void cue(PlayerRef player, Loc at, double radius, Rgb color) {
    cue(at, new FxCue(BrewingDeclarations.Cues.MUDSLINGER, FxArgs.builder().color("color", color)
            .number("radius", radius).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .ring(Particles.dust(color, 0.8F), radius * 0.8D, getConfig().fallbackRingPoints, 0.1D)
            .sound(SPLASH_BREAK, 0.4F, 1.1F));
  }

  @ConfigDescription("With a harmful brew of yours as the active dose, Clod Hurler's clods carry it, burst where they land and fly at more targets.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Hostiles each dig throws a clod at, at levels 1, 2 and 3.", impact = "Higher values dose more creatures per dig.")
    int[] targetsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Radius of each clod's burst at levels 1, 2 and 3, in blocks.", impact = "Higher values catch creatures standing near the target.")
    double[] burstByLevel = {2D, 2.5D, 3D};
    @ConfigDoc(value = "Share of the brew's length each burst gives at levels 1, 2 and 3.", impact = "Higher values make each burst last longer.")
    double[] lengthByLevel = {0.6D, 0.8D, 1D};
    @ConfigDoc(value = "Share of a bottle each clod draws, rounded to whole quarters of a bottle over several clods.", impact = "Lower values make a bottle last more clods.")
    double dosePerClod = 0.125D;
    @ConfigDoc(value = "Dust points in the plain burst ring.", impact = "Higher values draw a fuller ring without the Adapt client.")
    int fallbackRingPoints = 12;

    public Config() {
      cooldownMillisByLevel = new long[]{0L, 0L, 0L};
    }
  }
}
