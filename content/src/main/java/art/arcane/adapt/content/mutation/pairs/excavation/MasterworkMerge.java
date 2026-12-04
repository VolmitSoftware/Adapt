package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.excavation.ExcavationOmniTool;
import art.arcane.adapt.content.item.multiItems.OmniTool;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;

/**
 * Excavation leading Crafting, second ability: OMNI T.O.O.L. makes room for more tools. A merge that would overflow
 * its slots goes through while it fits the extra room. Masterwork's bonus lives on each tool and travels with it
 * inside the merge, so the room is what this adds.
 */
public final class MasterworkMerge extends PairAbility<MasterworkMerge.Config> {
  private static final OmniTool OMNI_TOOL = new OmniTool();
  private int[] room;

  public MasterworkMerge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("anvil"));
    requires(ExcavationOmniTool.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().extraSlotsByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(InventoryClickEvent e) {
    PlayerRef player = e.player();
    ExcavationOmniTool omni = PairAbility.owned(ExcavationOmniTool.ID, ExcavationOmniTool.class);
    int omniLevel = omni == null || !omni.isEnabled() ? 0 : omni.getActiveLevel(player);
    int level = getActiveLevel(player);
    if (omniLevel <= 0 || level <= 0 || e.clickedKind() == null || e.click() != ClickKind.SHIFT_LEFT
        || e.action() != InventoryAction.MOVE_TO_OTHER_INVENTORY || e.cursor() == null || e.currentItem() == null
        || !OMNI_TOOL.supportsItem(e.cursor()) || !OMNI_TOOL.supportsItem(e.currentItem())) {
      return;
    }
    int components = OMNI_TOOL.explode(e.cursor()).size() + OMNI_TOOL.explode(e.currentItem()).size();
    int base = omni.getSlots(omniLevel);
    int extra = byLevel(getConfig().extraSlotsByLevel, level);
    if (components > base && components <= base + extra) {
      room = new int[] {components, base, extra};
      fire(player, null, player.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    InventoryClickEvent e = context(InventoryClickEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    ItemRef cursor = e.cursor().copy();
    ItemRef clicked = e.currentItem().copy();
    e.setCancelled(true);
    e.setCursor(AdaptApi.platform().host().items().empty());
    ItemRef merged = OMNI_TOOL.build(cursor, clicked);
    int[] slots = room;
    if (slots != null) {
      OmniTool.slots(merged, slots[0], slots[1], slots[2]);
    }
    e.setCurrentItem(merged);
    return Outcome.INSTANT;
  }

  @ConfigDescription("OMNI T.O.O.L. holds more tools.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra tool slots at levels 1, 2 and 3.", impact = "Higher values merge more tools into one.")
    int[] extraSlotsByLevel = {1, 2, 3};
  }
}
