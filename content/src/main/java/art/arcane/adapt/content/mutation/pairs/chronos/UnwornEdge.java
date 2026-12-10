package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.UseDebounce;
import art.arcane.adapt.content.adaptation.chronos.ChronosTimeInABottle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Chronos leading Crafting, first ability: using a chrono bottle while a worn tool or armor piece is in your off hand
 * spends stored time rewinding its wear.
 */
public final class UnwornEdge extends PairAbility<UnwornEdge.Config> {
  public UnwornEdge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("anvil"));
    requires(ChronosTimeInABottle.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().perSecondByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().perUseByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.LOW)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    InteractAction action = e.action();
    ItemRef worn = player.inventory().offHand();
    if (e.hand() != Hand.MAIN_HAND || (action != InteractAction.RIGHT_CLICK_AIR && action != InteractAction.RIGHT_CLICK_BLOCK)
        || worn.isEmpty() || worn.maxDamage() <= 0 || worn.damage() <= 0
        || AuraKit.stored(player, Hand.MAIN_HAND) <= 0D || getActiveLevel(player) <= 0 || !AuraKit.bottles(player)
        || !UseDebounce.mayUse(e)) {
      return;
    }
    if (fire(player, null, player.location(), false)) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ItemRef worn = player.inventory().offHand();
    int max = worn.maxDamage();
    if (worn.isEmpty() || max <= 0 || worn.damage() <= 0) {
      return Outcome.MISSED;
    }
    double perSecond = byLevel(getConfig().perSecondByLevel, use.level()) * max;
    double stored = AuraKit.stored(player, Hand.MAIN_HAND);
    int restored = (int) Math.min(worn.damage(), Math.min(byLevel(getConfig().perUseByLevel, use.level()) * max,
        Math.floor(stored * perSecond)));
    if (restored <= 0 || !AuraKit.spend(player, Hand.MAIN_HAND, restored / perSecond)) {
      return Outcome.MISSED;
    }
    worn.setDamage(worn.damage() - restored);
    player.inventory().setOffHand(worn);
    ChronosTimeInABottle.entityUseFx(this, player.location().add(0D, 1D, 0D), player);
    return Outcome.INSTANT;
  }

  @ConfigDescription("A chrono bottle spends stored time rewinding the wear on the item in your off hand.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of full durability restored per stored second at levels 1, 2 and 3.", impact = "Higher values repair more per second.")
    double[] perSecondByLevel = {0.04D, 0.06D, 0.08D};
    @ConfigDoc(value = "Most of full durability one use restores at levels 1, 2 and 3.", impact = "Higher values repair more per use.")
    double[] perUseByLevel = {0.5D, 0.75D, 1D};
  }
}
