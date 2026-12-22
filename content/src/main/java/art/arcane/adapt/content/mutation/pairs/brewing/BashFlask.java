package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BashLanded;
import art.arcane.adapt.content.adaptation.brewing.BrewingDoses;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Brewing leading Blocking, first ability: a landed shield bash draws a quarter-dose of your active harmful splash or
 * lingering brew and bursts it over the creature you hit, at full length. The bashed creature takes it one level
 * higher; players and everything else in the burst take it as brewed.
 */
public final class BashFlask extends PairAbility<BashFlask.Config> {
  private static final Id GLASS_BREAK = Id.minecraft("block.glass.break");
  private static final Id SPLASH_BREAK = Id.minecraft("entity.splash_potion.break");
  private Subscription bashes = Subscription.NONE;

  public BashFlask(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("splash_potion"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.duration(cooldownMillis(level), 0), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    bashes = BashLanded.listen(this::bashed);
  }

  @Override
  public void unregister() {
    bashes.cancel();
    bashes = Subscription.NONE;
    super.unregister();
  }

  private void bashed(BashLanded bash) {
    PlayerRef striker = bash.striker();
    if (getActiveLevel(striker) > 0 && dose(striker) != null) {
      fire(striker, bash.target(), bash.target().location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef target = use.target();
    BrewingDoses.Dose dose = dose(player);
    if (target == null || dose == null || !target.isValid() || !TargetRules.harmable(this, player, target)) {
      return Outcome.MISSED;
    }
    List<EffectInstance> effects = dose.effects();
    Rgb color = BrewFx.color(effects);
    BrewingDoses.take(player, dose);
    Brews.dose(this, player, target, target instanceof PlayerRef ? effects : raised(effects));
    double radius = byLevel(getConfig().radiusByLevel, use.level());
    Loc at = target.location();
    for (EntityRef entity : at.world().nearbyEntities(at.position(), radius, radius / 2D + 1D, radius)) {
      if (entity instanceof LivingRef living && !living.uuid().equals(target.uuid()) && living.isValid()
          && at.distance(living.location()) <= radius && !TargetRules.isAlly(player, living)) {
        Brews.dose(this, player, living, effects);
      }
    }
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    Loc contact = FxAnchors.contact(target, player.location());
    cue(at, new FxCue(BrewingDeclarations.Cues.BASH_FLASK, FxArgs.builder().color("color", color).number("radius", radius)
            .vector("contact", contact.position()).number("height", FxAnchors.SHIELD_HEIGHT).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .ring(BrewFx.swirl(color), radius, 24, FxAnchors.SHIELD_HEIGHT)
            .particle(BrewFx.swirl(color), 6, 0D, target.height() * 0.6D, 0D, 0.3D, 0.05D)
            .chord(GLASS_BREAK, 0.7F, 0.6F, SPLASH_BREAK, 0.5F, 0.9F));
    return Outcome.QUIET;
  }

  /** Each effect one level higher, as the bashed creature takes it. */
  static List<EffectInstance> raised(List<EffectInstance> effects) {
    List<EffectInstance> raised = new ArrayList<>(effects.size());
    for (EffectInstance effect : effects) {
      raised.add(EffectInstance.of(effect.type(), effect.durationTicks(), effect.amplifier() + 1));
    }
    return raised;
  }

  /** The active harmful splash or lingering brew of the player's that a bash draws from, or null. */
  private static @Nullable BrewingDoses.Dose dose(PlayerRef player) {
    return BrewingDoses.findMatching(player, (ItemRef item) -> thrown(item) && Brews.brewedBy(item, player)
        && Brews.anyHarmful(BrewingDoses.effects(item)));
  }

  private static boolean thrown(ItemRef item) {
    Id type = item.type();
    return Potions.Type.SPLASH.material().equals(type) || Potions.Type.LINGERING.material().equals(type);
  }

  @ConfigDescription("A landed shield bash bursts a quarter-dose of your active harmful brew over the creature you hit, a level stronger on it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius of the burst around the bashed creature at levels 1, 2 and 3, in blocks.", impact = "Higher values catch more of a pack.")
    double[] radiusByLevel = {2D, 3D, 4D};

    public Config() {
      cooldownMillisByLevel = new long[]{4_000L, 3_000L, 2_000L};
    }
  }
}
