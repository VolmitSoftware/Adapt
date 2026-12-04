package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingBooks;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.item.multiItems.OmniTool;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Enchanting leading Excavation, second ability: a book clicked onto an OMNI tool enchants the tools inside it too. */
public final class OmniBinding extends PairAbility<OmniBinding.Config> {
  private static final OmniTool OMNI = new OmniTool();

  public OmniBinding(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("diamond_shovel"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().toolsByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(InventoryClickEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !EnchantingPairKit.isBookClick(e) || !OMNI.isMultiItem(e.currentItem())) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    InventoryClickEvent e = context(InventoryClickEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    Map<Id, Integer> book = e.cursor().storedEnchantments();
    int left = byLevel(getConfig().toolsByLevel, use.level());
    ItemRef showing = OMNI.getRealItem(e.currentItem());
    List<ItemRef> inside = new ArrayList<>(OMNI.getItems(e.currentItem()));
    int bound = 0;
    if (bind(showing, book)) {
      bound++;
    }
    for (int i = 0; i < inside.size() && bound < left; i++) {
      ItemRef tool = inside.get(i).copy();
      if (bind(tool, book)) {
        inside.set(i, tool);
        bound++;
      }
    }
    if (bound == 0) {
      return Outcome.MISSED;
    }
    OMNI.setItems(showing, inside);
    e.setCancelled(true);
    e.setCurrentItem(showing);
    e.setCursor(AdaptApi.platform().host().items().empty());
    PlayerRef player = use.player();
    if (EnchantingCues.registered()) {
      EnchantingDeclarations.BOUND_TOOLS.write(showing, boundList(showing, inside));
      e.setCurrentItem(showing);
    }
    EnchantingCues.play(this, player.eyeLocation(), EnchantingDeclarations.CUE_OMNI_BIND, EnchantingCues.facing(player), FxPriority.TRANSITION, player,
        (FxEmitter fx) -> fx
            .particle(Particles.ENCHANT, 10, 0, 0, 0, 0.5D, 0.05D)
            .sound(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.8F, 1.6F));
    return Outcome.INSTANT;
  }

  /** One line per enchanted tool in the OMNI tool, its item and enchantment names as client translations. */
  static String boundList(ItemRef showing, List<ItemRef> inside) {
    List<ItemRef> all = new ArrayList<>(inside.size() + 1);
    all.add(showing);
    all.addAll(inside);
    List<String> lines = new ArrayList<>(all.size());
    for (ItemRef tool : all) {
      if (tool.enchantments().isEmpty()) {
        continue;
      }
      List<String> enchants = new ArrayList<>(tool.enchantments().size());
      tool.enchantments().forEach((Id enchant, Integer level) -> enchants.add(EnchantingBooks.name(enchant) + " " + level));
      lines.add("<gray><lang:item." + tool.type().namespace() + "." + tool.type().path() + ">: "
          + String.join(", ", enchants) + "</gray>");
    }
    return String.join("\n", lines);
  }

  /** Writes what the tool can take from the book onto it; true when it took anything. */
  private static boolean bind(ItemRef tool, Map<Id, Integer> book) {
    EnchantingBooks.Merge merge = EnchantingBooks.merge(tool, book);
    if (!merge.changed()) {
      return false;
    }
    EnchantingBooks.writeEnchantments(tool, merge.merged());
    return true;
  }

  @ConfigDescription("Clicking an enchanted book onto an OMNI tool enchants the tools inside it as well.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Tools one book enchants, the one showing included, at levels 1, 2 and 3.", impact = "Higher values spread a book over more tools.")
    int[] toolsByLevel = {2, 3, 5};
  }
}
