package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.value.Id;
import java.util.ArrayList;
import java.util.List;

/**
 * Axes leading Golemancy, second ability: logs and leaves that do not fit in your inventory go to your nearest Gatherer
 * golem instead of the ground at your feet, and it carries them home with the rest of its haul.
 */
public final class OverflowCart extends PairAbility<OverflowCart.Config> {
  public OverflowCart(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chest_minecart"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    Id broken = e.brokenState().type();
    if (player == null || e.items().isEmpty() || !(ItemKinds.isLog(broken) || ItemKinds.isLeaves(broken))
        || !ItemKinds.isAxe(player.inventory().mainHand()) || getActiveLevel(player) <= 0 || !overflows(player, e)) {
      return;
    }
    fire(player, null, e.block().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockDropItemEvent e = context(BlockDropItemEvent.class);
    PlayerRef player = use.player();
    if (e == null) {
      return Outcome.MISSED;
    }
    LivingRef gatherer = null;
    for (LivingRef golem : Golems.near(player, player.location(), byLevel(getConfig().rangeByLevel, use.level()))) {
      if (Golems.gathers(golem)) {
        gatherer = golem;
        break;
      }
    }
    if (gatherer == null) {
      return Outcome.MISSED;
    }
    List<ItemEntityRef> sent = new ArrayList<>();
    for (ItemEntityRef drop : e.items()) {
      if (player.inventory().remainingAfterAdd(drop.item()) > 0) {
        sent.add(drop);
      }
    }
    LivingRef cart = gatherer;
    boolean flown = false;
    for (ItemEntityRef drop : sent) {
      if (AxeFidelity.flyIn(drop.item(), drop.location(), cart)) {
        flown = true;
        AdaptApi.scheduler().runEntity(drop, () -> drop.teleport(cart.location().add(0D, 0.5D, 0D), TeleportCause.PLUGIN),
            AxeFidelity.FLY_IN_TICKS);
      } else {
        drop.teleport(cart.location().add(0D, 0.5D, 0D), TeleportCause.PLUGIN);
      }
    }
    if (flown && !sent.isEmpty()) {
      AxesKit.carry(cart, sent.get(0).item(), getConfig().cargoTicks);
    }
    return sent.isEmpty() ? Outcome.MISSED : Outcome.INSTANT;
  }

  /** Whether some drop of {@code e} does not fit in the player's inventory. */
  static boolean overflows(PlayerRef player, BlockDropItemEvent e) {
    for (ItemEntityRef drop : e.items()) {
      if (player.inventory().remainingAfterAdd(drop.item()) > 0) {
        return true;
      }
    }
    return false;
  }

  @ConfigDescription("Logs and leaves that do not fit in your inventory go to your nearest Gatherer golem instead.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around you the Gatherer golem is found in at levels 1, 2 and 3.", impact = "Higher values reach golems farther off.")
    double[] rangeByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Ticks the Gatherer shows overflow as carried cargo on modded servers.", impact = "Higher values keep the cargo in view longer.")
    int cargoTicks = 100;
  }
}
