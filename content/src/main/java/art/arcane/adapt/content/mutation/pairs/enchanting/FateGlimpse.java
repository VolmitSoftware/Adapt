package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingRerolls;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

/**
 * Enchanting leading Chronos, second ability: sneak right-click an enchanting table with a Time in a Bottle in your
 * off hand to roll new offers for bottled time, as often as the time lasts.
 */
public final class FateGlimpse extends PairAbility<FateGlimpse.Config> {
  private Subscription glimpseKey = Subscription.NONE;

  public FateGlimpse(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("amethyst_shard"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().secondsPerLookByLevel, level) * 1000D, 0), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    glimpseKey.cancel();
    glimpseKey = BindingRoute.on(this, EnchantingDeclarations.FATE_GLIMPSE, this::pressed);
  }

  @Override
  public void unregister() {
    glimpseKey.cancel();
    glimpseKey = Subscription.NONE;
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    if (!BindingRoute.vanilla(e.player(), EnchantingDeclarations.FATE_GLIMPSE)) {
      return;
    }
    PlayerRef player = e.player();
    BlockRef table = e.clickedBlock();
    if (e.isCancelled() || e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND || !player.isSneaking()
        || !ready(player, table)) {
      return;
    }
    fire(player, null, table.location().add(0.5D, 1D, 0.5D), false, e);
  }

  private void pressed(PlayerRef player) {
    BlockRef table = player.targetBlock(5);
    if (ready(player, table)) {
      fire(player, null, table.location().add(0.5D, 1D, 0.5D), false, EnchantingDeclarations.FATE_GLIMPSE);
    }
  }

  private boolean ready(PlayerRef player, @Nullable BlockRef table) {
    return table != null && EnchantingRerolls.ENCHANTING_TABLE.equals(table.type()) && getActiveLevel(player) > 0
        && bottle(player) != null;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerInteractEvent e = context(PlayerInteractEvent.class);
    PlayerRef player = use.player();
    ItemRef bottle = bottle(player);
    double cost = byLevel(getConfig().secondsPerLookByLevel, use.level());
    if ((e == null && context(Binding.class) == null) || bottle == null || ChronoTimeBottle.getStoredSeconds(bottle) < cost) {
      return Outcome.MISSED;
    }
    ItemRef spent = bottle.copy();
    ChronoTimeBottle.setStoredSeconds(spent, ChronoTimeBottle.getStoredSeconds(bottle) - cost);
    player.inventory().setOffHand(spent);
    if (e != null) {
      e.setCancelled(true);
    }
    EnchantingPairKit.reseed(player, getConfig().tableCooldownTicks);
    EnchantingCues.reroll(this, use.center(), AdaptParticles.SAND_GRAIN.type(), player, (FxEmitter fx) -> fx
        .particle(Particles.REVERSE_PORTAL, 12, 0, 0.4D, 0, 0.5D, 0.05D)
        .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.8F, 0.7F));
    return Outcome.INSTANT;
  }

  private static @Nullable ItemRef bottle(PlayerRef player) {
    ItemRef off = player.inventory().offHand();
    return off != null && ChronoTimeBottle.isBindableItem(off) ? off : null;
  }

  @ConfigDescription("Sneak right-click an enchanting table with a Time in a Bottle in your off hand to reroll for bottled time.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bottled seconds one reroll costs at levels 1, 2 and 3.", impact = "Lower values make rerolls cheaper.")
    double[] secondsPerLookByLevel = {30D, 20D, 10D};
    @ConfigDoc(value = "Ticks the enchanting table waits after a reroll, shared with Offer Reroll.", impact = "Lower values allow faster rerolls.")
    int tableCooldownTicks = 20;
  }
}
