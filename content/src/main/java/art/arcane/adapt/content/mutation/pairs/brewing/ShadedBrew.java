package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.BrewEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Brewing leading Stealth, third ability: a stand of yours that no sky light reaches gets a larger Lingering Brew bonus. The extra
 * length Lingering Brew gave each potion grows by a share; a potion Lingering Brew did not touch is left as it is.
 */
public final class ShadedBrew extends PairAbility<ShadedBrew.Config> {
  public ShadedBrew(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("black_candle"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().darkSkyLight), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BrewEvent e) {
    UUID owner = e.isCancelled() || e.block().skyLight() > getConfig().darkSkyLight ? null
        : BlockOwners.owner(e.block()).orElse(null);
    PlayerRef brewer = owner == null ? null : AdaptApi.platform().host().player(owner);
    if (brewer != null && getActiveLevel(brewer) > 0) {
      fire(brewer, null, e.block().center(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BrewEvent e = context(BrewEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    double bonus = byLevel(getConfig().bonusByLevel, use.level());
    int deepened = 0;
    for (int slot = 0; slot < e.results().size(); slot++) {
      ItemRef potion = e.results().get(slot);
      Optional<PotionContents> contents = potion.potionContents();
      if (contents.isEmpty() || contents.get().potion() == null || contents.get().customEffects().isEmpty()) {
        continue;
      }
      List<EffectInstance> base = Brews.effects(PotionContents.of(contents.get().potion()));
      List<EffectInstance> longer = new ArrayList<>();
      boolean any = false;
      for (EffectInstance effect : contents.get().customEffects()) {
        EffectInstance plain = base.stream().filter((EffectInstance b) -> b.type().equals(effect.type())).findFirst().orElse(null);
        if (plain != null && !effect.isInfinite() && effect.durationTicks() > plain.durationTicks()) {
          int extra = effect.durationTicks() - plain.durationTicks();
          longer.add(Brews.withDuration(effect, effect.durationTicks() + (int) Math.round(extra * bonus)));
          any = true;
        } else {
          longer.add(effect);
        }
      }
      if (any) {
        Brews.setEffects(potion, longer);
        ItemVariants.apply(potion, ItemVariants.SMOKED_GLASS);
        e.results().set(slot, potion);
        deepened++;
      }
    }
    if (deepened <= 0) {
      return Outcome.MISSED;
    }
    cue(use.center(), FxCue.of(BrewingDeclarations.Cues.SHADE_SMOKE), FxPriority.AMBIENT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fallback) -> fallback
        .particle(Particles.SMOKE, 1, 0, 0.25D, 0, 0.08D, 0.003D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Your stands where no sky light reaches give a larger Lingering Brew bonus.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra share of Lingering Brew's added length at levels 1, 2 and 3.", impact = "Higher values brew longer potions in the dark.")
    double[] bonusByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Highest sky light at the stand that counts as shaded; torches and lanterns are ignored.", impact = "Higher values accept stands nearer an opening to the sky.")
    int darkSkyLight = 0;
  }
}
