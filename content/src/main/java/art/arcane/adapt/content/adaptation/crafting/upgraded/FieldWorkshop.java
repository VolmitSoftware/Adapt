package art.arcane.adapt.content.adaptation.crafting.upgraded;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.crafting.CraftingRefusals;
import art.arcane.adapt.content.adaptation.crafting.PortableStations;
import art.arcane.adapt.platform.entity.CraftingStation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/**
 * Portable Tables, A Boutilier's Backpacks and Bulk Artisan fused: open a workstation from your hand, carry whole
 * stacks in a backpack, and craft whole batches at once. It hands out the Artisan's Ledger, whose pages hold recipes
 * crafted straight from the inventory and backpacks, and workstations carried along.
 */
public class FieldWorkshop extends SkillUpgrade<FieldWorkshop.Config> {
  public static final Id ID = Id.adapt("crafting/upgrade/field_workshop");

  private final PortableStations.Feedback feedback = new PortableStations.Feedback() {
    @Override
    public void hungry(PlayerRef p, Loc handTip) {
      CraftingRefusals.refuse(FieldWorkshop.this, p, CraftingRefusals.TOO_HUNGRY);
    }

    @Override
    public void opened(PlayerRef p, Loc handTip) {
    }
  };

  private final PortableStations stations = new PortableStations(this);

  public FieldWorkshop() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("crafting_table"));
    registerTool(new ArtisansLedger(this));
  }

  @Override
  public void addStats(int level, StatLines v) {
    grantedLore(v, level);
    statLore(v, TextFormat.RED, "- ", getConfig().hungerCost, 2);
    statLore(v, pages(level), 3);
    statLore(v, chainDepth(level), 4);
  }

  int pages(int level) {
    return Math.max(1, getConfig().pagesBase + ((level - 1) * getConfig().pagesPerLevel));
  }

  int chainDepth(int level) {
    return Math.max(0, getConfig().chainDepthBase + ((level - 1) * getConfig().chainDepthPerLevel));
  }

  boolean openStation(PlayerRef p, Id item, CraftingStation station) {
    if (p.hasCooldown(item)) {
      CraftingRefusals.refuse(this, p, CraftingRefusals.NOT_READY);
      return false;
    }
    if (!stations.open(p, item, station, getConfig().cooldownTicks, getConfig().hungerCost, feedback)) {
      return false;
    }
    addStat(p, "crafting.field-workshop.ledger-stations", 1);
    cue(p, MutationCue.WORK);
    return true;
  }

  void crafted(PlayerRef p, int crafts) {
    addStat(p, "crafting.field-workshop.ledger-crafts", crafts);
    cue(p, MutationCue.WORK);
  }

  @ConfigDescription("Open workstations from your hand, carry whole stacks in backpacks, craft whole batches at once, and keep recipes and workstations in an Artisan's Ledger.")
  public static class Config extends SkillUpgrade.ToolConfig {
    @ConfigDoc(value = "Ticks before the same workstation can be opened from a Ledger page again.", impact = "Lower values let you reopen stations sooner.")
    int cooldownTicks = 60;
    @ConfigDoc(value = "Hunger points taken each time a workstation opens from a Ledger page.", impact = "Higher values make Ledger stations cost more food; 0 makes them free.")
    int hungerCost = 1;
    @ConfigDoc(value = "Ledger pages at level 1.", impact = "Higher values store more recipes and workstations.")
    int pagesBase = 4;
    @ConfigDoc(value = "Ledger pages added per level after the first.", impact = "Higher values reward higher levels with more pages.")
    int pagesPerLevel = 4;
    @ConfigDoc(value = "How many steps of stored parts a Ledger craft makes on the way at level 1.", impact = "Higher values craft deeper chains such as planks to sticks to a tool.")
    int chainDepthBase = 1;
    @ConfigDoc(value = "Chain steps added per level after the first.", impact = "Higher values let higher levels craft longer chains.")
    int chainDepthPerLevel = 1;
  }
}
