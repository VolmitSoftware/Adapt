package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Seaborne leading Brewing, first ability: while wet, harmful effects wear off faster and helpful ones last longer. */
public final class RainDilution extends PairAbility<RainDilution.Config> {
  private static final Rgb RAIN = new Rgb(90, 150, 230);
  private static final int TICKS_PER_SECOND = 20;

  public RainDilution(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("potion"));
    setInterval(1000L);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "x" + Format.f(byLevel(getConfig().wearByLevel, level), 1), 1);
    statLore(v, "+" + Format.duration(byLevel(getConfig().gainTicksByLevel, level) * 50L, 2), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile learner : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = learner.player();
      if (player != null) {
        withPlayerThread(player, () -> soak(player));
      }
    }
  }

  void soak(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0 || !SeaborneKit.wet(player)) {
      return;
    }
    int extraWear = (int) Math.round((byLevel(getConfig().wearByLevel, level) - 1D) * TICKS_PER_SECOND);
    int gain = byLevel(getConfig().gainTicksByLevel, level);
    Set<Id> brewed = new HashSet<>();
    for (EffectInstance own : Brews.runningBrews(player)) {
      brewed.add(own.type());
    }
    for (EffectInstance effect : List.copyOf(player.effects())) {
      if (effect.isInfinite()) {
        continue;
      }
      EffectCategory category = AdaptApi.platform().host().registries().effectCategory(effect.type());
      int duration;
      if (category == EffectCategory.HARMFUL) {
        duration = effect.durationTicks() - extraWear;
      } else if (category == EffectCategory.BENEFICIAL && brewed.contains(effect.type())
          && effect.durationTicks() < getConfig().maxTicks) {
        duration = Math.min(getConfig().maxTicks, effect.durationTicks() + gain);
      } else {
        continue;
      }
      player.removeEffect(effect.type());
      ScreenPort screen = ScreenPort.current();
      if (screen.renders(player)) {
        screen.hud(player, HudWidgets.EFFECT_RING, FxArgs.builder().id(HudWidgets.EFFECT, effect.type())
            .flag(HudWidgets.PULSE, true).color(HudWidgets.COLOR, RAIN).text(HudWidgets.KEY, effect.type().toString())
            .integer(HudWidgets.TICKS, 20).build());
      }
      if (duration > 0) {
        player.addEffect(EffectInstance.of(effect.type(), duration, effect.amplifier())
            .withAmbient(effect.ambient()).withParticles(effect.particles()).withIcon(effect.icon()));
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    return Outcome.MISSED;
  }

  @ConfigDescription("While you are wet, harmful effects on you wear off faster and your helpful potion effects gain time for each second you stay wet.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many times as fast harmful effects wear off while wet at levels 1, 2 and 3.", impact = "Higher values clear poisons and the like faster.")
    double[] wearByLevel = {1.5D, 2D, 3D};
    @ConfigDoc(value = "Ticks helpful effects gain per wet second at levels 1, 2 and 3.", impact = "Higher values stretch your buffs more.")
    int[] gainTicksByLevel = {5, 10, 20};
    @ConfigDoc(value = "Longest a helpful effect can be stretched to, in ticks.", impact = "Higher values let buffs grow longer.")
    int maxTicks = 9600;
  }
}
