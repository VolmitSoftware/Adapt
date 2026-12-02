package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

/**
 * Blocking leading Herbalism, third ability: part of the damage Interpose pulls onto your shield is paid from your food
 * instead, as Hungry Shield pays for your own hits, so the shield is spared that wear.
 */
public final class SharedLarder extends ShieldAbility<SharedLarder.Config> {
  private static final Rgb LARDER = Rgb.of(0xA0703A);
  private static final int POUR_TICKS = 10;
  public SharedLarder(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bread"), Hook.INTERPOSE);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Override
  protected void onInterpose(PlayerRef guard, PlayerRef ally, EntityDamageEvent hit, double redirected) {
    if (guard.foodLevel() > getConfig().minFood) {
      fire(guard, ally, null, false, redirected);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Double redirected = context(Double.class);
    PlayerRef guard = use.player();
    if (redirected == null) {
      return Outcome.MISSED;
    }
    double share = redirected * byLevel(getConfig().shareByLevel, use.level());
    int food = Math.min(guard.foodLevel() - getConfig().minFood, (int) Math.ceil(share * getConfig().foodPerDamage));
    if (food <= 0) {
      return Outcome.MISSED;
    }
    int before = guard.foodLevel();
    guard.setFoodLevel(before - food);
    ScreenPort.current().hud(guard, HudWidgets.FOOD_POUR, FxArgs.builder().number(HudWidgets.FROM, before / 20D)
        .number(HudWidgets.VALUE, (before - food) / 20D).integer(HudWidgets.TICKS, POUR_TICKS)
        .color(HudWidgets.COLOR, LARDER).build());
    int spared = (int) Math.floor(food / getConfig().foodPerDamage);
    AdaptApi.scheduler().runEntity(guard, () -> ShieldWear.mend(this, guard, spared), 1);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Part of the damage Interpose pulls onto your shield is paid from your food instead of the shield.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the pulled damage paid from food at levels 1, 2 and 3.", impact = "Higher values spare the shield more.")
    double[] shareByLevel = {0.2D, 0.35D, 0.5D};
    @ConfigDoc(value = "Food points paid per point of damage.", impact = "Higher values make the larder cost more food.")
    double foodPerDamage = 1D;
    @ConfigDoc(value = "Food left that the larder never spends.", impact = "Higher values keep you fed but spare less.")
    int minFood = 6;
  }
}
