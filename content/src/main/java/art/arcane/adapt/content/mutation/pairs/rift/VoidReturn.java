package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingDeconstruction;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.adaptation.rift.RiftItemMoves;
import art.arcane.adapt.content.adaptation.rift.RiftVoidMagnet;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemBreakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Rift leading Crafting, third ability: a tool or piece of armor that breaks is salvaged as Deconstruction would,
 * into a share of the main material of its crafting recipe, and the parts go to your ender chest.
 */
public final class VoidReturn extends PairAbility<VoidReturn.Config> {
  private static final Set<PlayerItemBreakEvent> SALVAGED = Collections.newSetFromMap(new WeakHashMap<>());

  public VoidReturn(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shears"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemBreakEvent e) {
    PlayerRef player = e.player();
    ItemRef item = e.item();
    if (item.maxDamage() <= 0 || GolemItems.isGolemItem(item) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  /** Whether Void Return already paid for the break {@code e}, so nothing else hands the item back too. */
  public static boolean salvaged(PlayerItemBreakEvent e) {
    synchronized (SALVAGED) {
      return SALVAGED.contains(e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerItemBreakEvent e = context(PlayerItemBreakEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    Material material = mainMaterial(e.item().type());
    if (material == null) {
      return Outcome.MISSED;
    }
    int amount = (int) Math.round(material.count() * byLevel(getConfig().shareByLevel, use.level()));
    if (amount <= 0) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    RiftFidelity.tear(this, player.eyeLocation(), player);
    List<ItemRef> parts = new ArrayList<>();
    int maxStack = Math.max(1, AdaptApi.platform().host().items().maxStackSize(material.type()));
    for (int left = amount; left > 0; left -= maxStack) {
      parts.add(AdaptApi.platform().host().items().create(material.type(), Math.min(left, maxStack)));
    }
    if (!parts.isEmpty()) {
      RiftFidelity.intoTear(this, parts.getFirst().copyWithAmount(1), player.eyeLocation(), RiftFidelity.hand(player),
          player);
    }
    for (ItemRef spill : RiftItemMoves.put(player.inventory(), RiftItemMoves.put(player.enderChest(), parts))) {
      player.world().dropItemNaturally(player.location().position(), spill);
    }
    RiftVoidMagnet.pullFx(this, player, amount);
    synchronized (SALVAGED) {
      SALVAGED.add(e);
    }
    return Outcome.INSTANT;
  }

  /** The most used ingredient of the fullest crafting recipe for {@code type}, or null without one. */
  private static @Nullable Material mainMaterial(Id type) {
    ItemRef fresh = AdaptApi.platform().host().items().create(type, 1);
    Material best = null;
    int bestTotal = 0;
    for (RecipeView recipe : AdaptApi.platform().recipes().recipesFor(fresh)) {
      Map<Id, Integer> counts = CraftingDeconstruction.ingredientCounts(recipe);
      int total = 0;
      Material main = null;
      for (Map.Entry<Id, Integer> entry : counts.entrySet()) {
        total += entry.getValue();
        if (main == null || entry.getValue() > main.count()) {
          main = new Material(entry.getKey(), entry.getValue());
        }
      }
      if (main != null && total > bestTotal) {
        best = main;
        bestTotal = total;
      }
    }
    return best;
  }

  private record Material(Id type, int count) {
  }

  @ConfigDescription("Broken tools and armor are salvaged into your ender chest.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the main crafting material returned at levels 1, 2 and 3.", impact = "Higher values return more material; 1 returns all of it.")
    double[] shareByLevel = {0.25D, 0.40D, 0.50D};
  }
}
