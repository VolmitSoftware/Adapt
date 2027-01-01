package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingRerolls;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

/**
 * Offer Reroll's gesture, sneak right-click an enchanting table, paid in other items when Offer Reroll did not take
 * it: the abilities that let a skill's own materials stand in for lapis.
 */
abstract class PaidReroll<C extends PaidReroll.Config> extends PairAbility<C> {
  protected PaidReroll(MutationSlot slot, Class<C> config, Id icon) {
    super(slot, config, icon);
  }

  /** Whether {@code item} can pay for the reroll. */
  protected abstract boolean pays(ItemRef item);

  /** The particle of the payment crumbling into the table. */
  protected abstract Id feed();

  /** How many paying items one reroll takes at {@code level}. */
  protected int cost(PlayerRef player, int level) {
    return Math.max(1, byLevel(getConfig().costByLevel, level));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Math.max(1, byLevel(getConfig().costByLevel, level)), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND || !player.isSneaking()
        || getActiveLevel(player) <= 0 || player.hasCooldown(EnchantingRerolls.ENCHANTING_TABLE)) {
      return;
    }
    BlockRef table = e.clickedBlock();
    if (table == null || !EnchantingRerolls.ENCHANTING_TABLE.equals(table.type()) || !canInteract(player, table.location())) {
      return;
    }
    fire(player, null, table.location().add(0.5D, 1D, 0.5D), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    PlayerInteractEvent e = context(PlayerInteractEvent.class);
    if (e == null || !EnchantingPairKit.take(player, (ItemRef item) -> pays(item)
        && item.isSimilar(AdaptApi.platform().host().items().create(item.type(), 1)), cost(player, use.level()))) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    EnchantingPairKit.reseed(player, getConfig().tableCooldownTicks);
    HudStatus.cooldown(player, this, Math.max(1, getConfig().tableCooldownTicks) * 50L);
    EnchantingCues.reroll(this, use.center(), feed(), player, (FxEmitter fx) -> fx
        .particle(Particles.ENCHANT, 12, 0, 0.4D, 0, 0.6D, 0.1D)
        .sound(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.8F, 1.3F));
    return Outcome.INSTANT;
  }

  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Items one reroll takes at levels 1, 2 and 3.", impact = "Lower values make rerolls cheaper.")
    int[] costByLevel = {1, 1, 1};
    @ConfigDoc(value = "Ticks the enchanting table waits after a reroll, shared with Offer Reroll.", impact = "Lower values allow faster rerolls.")
    int tableCooldownTicks = 100;
  }
}
