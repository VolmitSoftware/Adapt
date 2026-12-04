package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeAutosmelt;
import art.arcane.adapt.content.adaptation.crafting.CraftingRefusals;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Crafting leading Pickaxe, first ability: raw iron, gold and copper smelt into ingots right in the grid, burning a
 * little coal from your inventory. The ingots then craft into anything, so raw ore works as its ingots in two steps.
 */
public final class GridSmelter extends PairAbility<GridSmelter.Config> {
  static final Map<Id, Id> INGOTS = Map.of(
      Id.minecraft("raw_iron"), Id.minecraft("iron_ingot"),
      Id.minecraft("raw_gold"), Id.minecraft("gold_ingot"),
      Id.minecraft("raw_copper"), Id.minecraft("copper_ingot"));
  private static final List<Id> FUELS = List.of(Id.minecraft("coal"), Id.minecraft("charcoal"));
  /** Raw ore already paid for by burned fuel. Kept through a quit, so a relog neither clears nor refunds it. */
  private final Map<UUID, Integer> paid = new ConcurrentHashMap<>();

  public GridSmelter(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("raw_iron"));
    for (Map.Entry<Id, Id> metal : INGOTS.entrySet()) {
      registerRecipe(RecipeSpec.shapeless(key(metal.getKey()), List.of(Ingredient.of(metal.getKey())),
          AdaptApi.platform().host().items().create(metal.getValue(), 1)));
    }
  }

  static Id key(Id raw) {
    return Id.adapt("crafting-grid-smelt-" + raw.path());
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().orePerCoalByLevel, level)), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(CraftItemEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0 || !isSmelt(e.recipeKey())) {
      return;
    }
    int amount = Refunds.batch(e) ? smeltable(e) : 1;
    if (!Refunds.takes(e)) {
      e.setCancelled(true);
      return;
    }
    if (!pay(player, amount, Math.max(1, byLevel(getConfig().orePerCoalByLevel, level)))) {
      e.setCancelled(true);
      CraftingRefusals.refuse(this, player, "adapt.mutated.signature.crafting.pickaxe.first.no_fuel");
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public void unregister() {
    paid.clear();
    super.unregister();
  }

  /** Burns the fuel {@code amount} raw ore still needs before it smelts; false, burning nothing, when it is short. */
  private boolean pay(PlayerRef player, int amount, int per) {
    int credit = paid.getOrDefault(player.uuid(), 0);
    int burns = Math.max(0, (amount - credit + per - 1) / per);
    Map<Id, Integer> burned = new LinkedHashMap<>();
    int left = burns;
    for (Id fuel : FUELS) {
      if (left <= 0) {
        break;
      }
      int taken = player.inventory().removeItem(fuel, left);
      if (taken > 0) {
        burned.put(fuel, taken);
        left -= taken;
      }
    }
    if (left > 0) {
      for (Map.Entry<Id, Integer> fuel : burned.entrySet()) {
        player.inventory().addItem(AdaptApi.platform().host().items().create(fuel.getKey(), fuel.getValue()));
      }
      return false;
    }
    paid.put(player.uuid(), credit + (burns * per) - amount);
    return true;
  }

  static boolean isSmelt(@Nullable Id recipe) {
    return recipe != null && "adapt".equals(recipe.namespace()) && recipe.path().startsWith("crafting-grid-smelt-");
  }

  @Override
  public Outcome run(BlockUse use) {
    CraftItemEvent e = context(CraftItemEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int amount = Refunds.batch(e) ? smeltable(e) : 1;
    if (use.level() >= 3) {
      int smelt = Parents.level(player, PickaxeAutosmelt.ID);
      int extra = 0;
      for (int ingot = 0; smelt > 0 && ingot < amount; ingot++) {
        if (ThreadLocalRandom.current().nextDouble() < PickaxeAutosmelt.getExtraDropChance(smelt)) {
          extra++;
        }
      }
      if (extra > 0) {
        Refunds.give(player, e.currentItem().type(), extra);
      }
    }
    Loc chest = player.location().add(0, 1, 0);
    cue(chest, new FxCue(CraftingPairCues.GRID_SMELTER, FxArgs.builder().vector("bench", Refunds.bench(player).position()
            .subtract(chest.position())).vector("direction", player.location().direction()).build()), FxPriority.AMBIENT,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.FLAME, 4, 0, 0.2D, 0, 0.2D, 0.02D)
            .sound(Sounds.BLOCK_FURNACE_FIRE_CRACKLE, 0.6F, 1.2F));
    return Outcome.INSTANT;
  }

  /** The raw ore a shift-click batch smelts: the smallest raw stack in the grid. */
  private static int smeltable(CraftItemEvent e) {
    int smallest = Integer.MAX_VALUE;
    for (ItemRef cell : e.matrix()) {
      if (cell != null && !cell.isEmpty() && INGOTS.containsKey(cell.type())) {
        smallest = Math.min(smallest, cell.amount());
      }
    }
    return smallest == Integer.MAX_VALUE ? 1 : smallest;
  }

  @ConfigDescription("Raw iron, gold and copper smelt into ingots in the crafting grid for a little coal from your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Raw ore smelted per coal or charcoal burned at levels 1, 2 and 3.", impact = "Higher values burn less fuel.")
    int[] orePerCoalByLevel = {8, 12, 16};
  }
}
