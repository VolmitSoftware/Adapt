package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.AnvilCostPort;
import art.arcane.adapt.content.adaptation.sword.SwordsHeirloomEdge;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareAnvilEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/** Enchanting leading Swords, second ability: anvil work on an Heirloom Edge sword costs fewer levels. */
public final class HeirloomInk extends PairAbility<HeirloomInk.Config> {
  private static final int ANVIL_RESULT_SLOT = 2;
  private final Map<UUID, Integer> quoted = playerState();

  public HeirloomInk(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_sword"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().discountByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PrepareAnvilEvent e) {
    PlayerRef player = e.player();
    quoted.remove(player.uuid());
    dropQuote(player);
    ItemRef sword = e.inputs().isEmpty() ? null : e.inputs().getFirst();
    if (e.repairCost() <= 1 || !ItemKinds.isSword(sword) || SwordsHeirloomEdge.bankedBonus(sword) <= 0D
        || getActiveLevel(player) <= 0) {
      return;
    }
    quote(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PrepareAnvilEvent e = context(PrepareAnvilEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    int reduced = Math.max(1, (int) Math.ceil(e.repairCost() * (1D - byLevel(getConfig().discountByLevel, use.level()))));
    if (reduced >= e.repairCost()) {
      return Outcome.MISSED;
    }
    AnvilCostPort anvils = AnvilCostPort.current();
    if (anvils.available()) {
      anvils.show(use.player(), e.repairCost(), reduced);
    }
    e.setRepairCost(reduced);
    quoted.put(use.player().uuid(), reduced);
    return Outcome.INSTANT;
  }

  /**
   * Taking the result spends the quote. Paper can charge the anvil's own cost even after the prepare event lowered it,
   * so the levels charged for the taken result are checked a tick later and anything above the quoted cost is handed
   * back.
   */
  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryClickEvent e) {
    PlayerRef player = e.player();
    Integer quote = quoted.get(player.uuid());
    if (quote == null || e.viewKind() != InventoryKind.ANVIL || e.rawSlot() != ANVIL_RESULT_SLOT
        || e.action() == InventoryAction.NOTHING || e.currentItem() == null || e.currentItem().isEmpty()) {
      return;
    }
    quoted.remove(player.uuid());
    spendQuote(player);
    int before = player.level();
    AdaptApi.scheduler().runEntity(player, () -> {
      int overcharged = (before - player.level()) - quote;
      if (overcharged > 0 && player.isOnline()) {
        player.setLevel(player.level() + overcharged);
      }
    }, 1L);
  }

  @ConfigDescription("Anvil work on a sword with Heirloom Edge costs fewer levels.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the anvil cost taken away at levels 1, 2 and 3.", impact = "Higher values make heirloom work cheaper.")
    double[] discountByLevel = {0.25D, 0.4D, 0.5D};
  }
}
