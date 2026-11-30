package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryShield;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Chronos leading Herbalism, third ability: part of each Borrowed Time payback pulse comes out of your food bar
 * before your health, as Hungry Shield would pay it.
 */
public final class BorrowedHarvest extends PairAbility<BorrowedHarvest.Config> {
  public BorrowedHarvest(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bread"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().foodShareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player) || e.damage() <= 0D
        || player.foodLevel() + player.saturation() <= getConfig().foodFloor || getActiveLevel(player) <= 0
        || !GuardKit.paying()) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    PlayerRef player = use.player();
    PlayerProfile profile = AdaptApi.players().find(player).orElse(null);
    if (e == null || profile == null) {
      return Outcome.MISSED;
    }
    double spare = player.foodLevel() + player.saturation() - getConfig().foodFloor;
    double fromFood = Math.min(spare, e.damage() * byLevel(getConfig().foodShareByLevel, use.level()));
    if (fromFood <= 0D) {
      return Outcome.MISSED;
    }
    profile.chargeFood(fromFood);
    e.setDamage(Math.max(0D, e.damage() - fromFood));
    HerbalismHungryShield.absorbFx(this, player, 0.8D, 3);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Borrowed Time's payback pulses are paid partly from your food bar.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of each payback pulse paid from food at levels 1, 2 and 3.", impact = "Higher values spare more health.")
    double[] foodShareByLevel = {0.4D, 0.6D, 0.8D};
    @ConfigDoc(value = "Food and saturation always left untouched.", impact = "Higher values keep more food in reserve.")
    double foodFloor = 2D;
  }
}
