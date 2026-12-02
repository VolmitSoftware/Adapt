package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosEffectStretch;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.chronos.ChronosOvertime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.Environment;

/**
 * Chronos leading Nether, third ability: in the Nether, Overtime gives Fire Resistance twice its usual extra time,
 * and on top of that Fire Resistance from food or drink, such as Crimson Feast's, lasts longer.
 */
public final class LongEmber extends PairAbility<LongEmber.Config> {
  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");
  private static final Rgb EMBER = new Rgb(255, 122, 38);

  public LongEmber(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crimson_fungus"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().longerByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityPotionEffectEvent e) {
    if (e.action() != EntityPotionEffectEvent.Action.ADDED || !(e.entity() instanceof PlayerRef player)
        || e.newEffect() == null || !FIRE_RESISTANCE.equals(e.newEffect().type()) || e.newEffect().isInfinite()
        || player.world().environment() != Environment.NETHER || getActiveLevel(player) <= 0) {
      return;
    }
    if (WatchKit.potionExtension(player) > 0D) {
      fire(player, null, player.location(), false, e.newEffect());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EffectInstance effect = context(EffectInstance.class);
    PlayerRef player = use.player();
    double extension = WatchKit.potionExtension(player);
    if (effect == null || extension <= 0D) {
      return Outcome.MISSED;
    }
    double share = extension + byLevel(getConfig().longerByLevel, use.level());
    int target = effect.durationTicks() + (int) Math.min(getConfig().maxBonusTicks, Math.round(effect.durationTicks() * share));
    AdaptApi.scheduler().runEntity(player, () -> {
      EffectInstance current = player.effect(FIRE_RESISTANCE);
      if (current == null || current.amplifier() != effect.amplifier() || current.durationTicks() >= target) {
        return;
      }
      ChronosEffectStretch.restore(player, EffectInstance.of(FIRE_RESISTANCE, target, effect.amplifier())
          .withAmbient(current.ambient()).withParticles(current.particles()).withIcon(current.icon()));
      ChronosOvertime.stretchFx(this, player, true);
      ChronosFidelity.effectRing(player, FIRE_RESISTANCE, (target - effect.durationTicks()) / (double) target,
          EMBER, target);
    }, 2L);
    return Outcome.INSTANT;
  }

  @ConfigDescription("In the Nether, Fire Resistance lasts much longer with Overtime.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra Fire Resistance time beyond Overtime's own at levels 1, 2 and 3, as a share of the effect.", impact = "Higher values keep you fireproof longer.")
    double[] longerByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Most ticks one Fire Resistance is lengthened by.", impact = "Higher values allow longer stretches.")
    int maxBonusTicks = 6000;
  }
}
