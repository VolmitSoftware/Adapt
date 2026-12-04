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
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeChisel;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import art.arcane.adapt.content.skill.CraftingDeclarations;

/**
 * Crafting leading Pickaxe, third ability: flint and an iron nugget craft a chisel that chisels ore as Ore Chisel does,
 * sparing your pickaxe, and wears out after a set number of uses.
 */
public final class ChiselKit extends PairAbility<ChiselKit.Config> {
  static final Id RECIPE = Id.adapt("crafting-chisel");
  private static final Id FLINT = Id.minecraft("flint");
  private static final DataKey<Integer> USES = DataKey.adapt("chisel_uses", DataCodecs.INT);

  public ChiselKit(MutationSlot slot) {
    super(slot, Config.class, FLINT);
    requires(PickaxeChisel.ID);
    registerRecipe(RecipeSpec.shapeless(RECIPE, List.of(Ingredient.of(FLINT), Ingredient.of(Id.minecraft("iron_nugget"))),
        AdaptApi.platform().host().items().create(FLINT, 1)));
    registerPairItem("chisel", () -> chisel(byLevel(getConfig().usesByLevel, 1)));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().usesByLevel, level)), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = false)
  public void on(PrepareItemCraftEvent e) {
    if (RECIPE.equals(e.recipeKey())) {
      int level = getActiveLevel(e.player());
      e.setResult(level > 0 ? chisel(byLevel(getConfig().usesByLevel, level)) : AdaptApi.platform().host().items().empty());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(CraftItemEvent e) {
    if (RECIPE.equals(e.recipeKey()) && (!Refunds.takes(e) || getActiveLevel(e.player()) <= 0)) {
      e.setCancelled(true);
    }
  }

  ItemRef chisel(int uses) {
    ItemRef chisel = CraftingDeclarations.stack(CraftingDeclarations.CHISEL, FLINT);
    chisel.setDisplayName(TextFormat.WHITE + Text.key(getLocalizationKey() + ".name").resolve());
    return withUses(chisel, uses);
  }

  private static ItemRef withUses(ItemRef chisel, int uses) {
    ItemRef marked = chisel.copyWithAmount(1);
    marked.data().set(USES, uses);
    List<String> lore = new ArrayList<>();
    lore.add(TextFormat.GRAY + "[" + uses + "]");
    marked.setLore(lore);
    return marked;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef ore = e.clickedBlock();
    ItemRef held = player.inventory().mainHand();
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND || ore == null
        || held.data().get(USES) == null || !ItemKinds.isOre(ore.state()) || PickaxeChisel.getDropFor(ore.type()) == null
        || getActiveLevel(player) <= 0 || !Parents.learned(player, PickaxeChisel.ID)) {
      return;
    }
    if (fire(player, null, ore.location(), Mutations.farmed(ore), ore)) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef ore = context(BlockRef.class);
    PlayerRef player = use.player();
    ItemRef held = player.inventory().mainHand();
    Integer uses = held.data().get(USES);
    if (ore == null || uses == null || uses <= 0 || !canBlockBreak(player, ore.location())
        || !PickaxeChisel.admits(player, ore, held)) {
      return Outcome.MISSED;
    }
    Id type = ore.type();
    if (ThreadLocalRandom.current().nextDouble() < getConfig().dropChance) {
      ore.world().dropItemNaturally(ore.center().position(), PickaxeChisel.getDropFor(type));
    }
    player.inventory().setMainHand(uses > 1 ? withUses(held, uses - 1) : AdaptApi.platform().host().items().empty());
    PickaxeChisel.crack(player, ore, held);
    Vec3 toward = player.eyeLocation().position().subtract(ore.center().position()).normalize();
    cue(ore.center(), new FxCue(CraftingDeclarations.CUE_CHISEL, FxArgs.builder().id("block", type).vector("toward", toward)
            .build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.CRIT, 6, 0, 0, 0, 0.08D, 0.1D)
            .sound(Sounds.BLOCK_STONE_HIT, 1F, 1.6F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Flint and an iron nugget craft a chisel that chisels ore like Ore Chisel without wearing your pickaxe.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Uses a chisel lasts at levels 1, 2 and 3.", impact = "Higher values make chisels last longer.")
    int[] usesByLevel = {8, 16, 24};
    @ConfigDoc(value = "Chance each use chips off a piece of the ore.", impact = "Higher values chip more ore.")
    double dropChance = 0.25D;

    public Config() {
      cooldownMillisByLevel = new long[]{1_000L, 1_000L, 1_000L};
    }
  }
}
