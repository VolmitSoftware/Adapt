package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.Armor;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulMarrowArmor;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Crafting leading Trag'oul, second ability: bones around a damaged armor piece mend it at the table, and a piece mended
 * this way takes a little more off each hit while Marrow Armor is learned.
 */
public final class OssuaryRepair extends PairAbility<OssuaryRepair.Config> {
  static final String RECIPE_PREFIX = "crafting-ossuary-";
  private static final DataKey<Double> MARROW = DataKey.adapt("ossuary_marrow", DataCodecs.DOUBLE);
  private static final Id BONE = Id.minecraft("bone");
  private static final int MOST_BONES = 8;
  private static final List<EquipmentSlot> WORN = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET);

  public OssuaryRepair(MutationSlot slot) {
    super(slot, Config.class, BONE);
    Set<Id> armor = new LinkedHashSet<>();
    for (String material : List.of("leather", "chainmail", "iron", "golden", "diamond", "netherite")) {
      for (String piece : List.of("helmet", "chestplate", "leggings", "boots")) {
        armor.add(Id.minecraft(material + "_" + piece));
      }
    }
    armor.add(Id.minecraft("turtle_helmet"));
    ItemRef shown = AdaptApi.platform().host().items().create(Id.minecraft("iron_chestplate"), 1);
    for (int bones = 1; bones <= MOST_BONES; bones++) {
      List<Ingredient> ingredients = new ArrayList<>();
      ingredients.add(new Ingredient.AnyOf(armor));
      for (int bone = 0; bone < bones; bone++) {
        ingredients.add(Ingredient.of(BONE));
      }
      registerRecipe(RecipeSpec.shapeless(Id.adapt(RECIPE_PREFIX + bones), ingredients, shown));
    }
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().repairPerBoneByLevel, level)), 1);
    statLore(v, Format.pc(byLevel(getConfig().marrowByLevel, level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PrepareItemCraftEvent e) {
    if (!isOssuary(e.recipeKey())) {
      return;
    }
    int level = getActiveLevel(e.player());
    ItemRef mended = level > 0 ? mended(e.matrix(), level) : null;
    e.setResult(mended == null ? AdaptApi.platform().host().items().empty() : mended);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    if (isOssuary(e.recipeKey()) && Refunds.takes(e)) {
      fire(e.player(), null, e.player().location(), false, e);
    }
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || e.damage() <= 0D || getActiveLevel(player) <= 0) {
      return;
    }
    if (!Parents.learned(player, TragoulMarrowArmor.ID)) {
      return;
    }
    double share = 0D;
    for (EquipmentSlot slot : WORN) {
      ItemRef worn = player.inventory().armor(slot);
      Double bonus = worn == null || worn.isEmpty() ? null : worn.data().get(MARROW);
      share += bonus == null ? 0D : bonus;
    }
    if (share > 0D) {
      e.setDamage(e.damage() * (1D - Math.min(getConfig().mostReduction, share * getConfig().marrowShare)));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    cue(use.player().location().add(0, 1, 0), FxCue.of(CraftingPairCues.OSSUARY_MEND), FxPriority.AMBIENT, FxKind.AESTHETIC,
        use.player(), (FxEmitter fx) -> fx.sound(Sounds.BLOCK_BONE_BLOCK_PLACE, 0.6F, 1.2F));
    return Outcome.INSTANT;
  }

  /** The armor piece in {@code matrix} mended by the bones around it, or null when there is no damaged piece. */
  @Nullable ItemRef mended(List<ItemRef> matrix, int level) {
    ItemRef piece = null;
    int bones = 0;
    for (ItemRef cell : matrix) {
      if (cell == null || cell.isEmpty()) {
        continue;
      }
      if (BONE.equals(cell.type())) {
        bones++;
      } else if (Armor.is(cell) && piece == null) {
        piece = cell;
      } else {
        return null;
      }
    }
    if (piece == null || piece.damage() <= 0 || bones <= 0) {
      return null;
    }
    ItemRef mended = piece.copyWithAmount(1);
    mended.setDamage(Math.max(0, piece.damage() - (bones * byLevel(getConfig().repairPerBoneByLevel, level))));
    mended.data().set(MARROW, byLevel(getConfig().marrowByLevel, level));
    ItemVariants.apply(mended, ItemVariants.OSSUARY_REPAIR);
    return mended;
  }

  private static boolean isOssuary(@Nullable Id recipe) {
    return recipe != null && "adapt".equals(recipe.namespace()) && recipe.path().startsWith(RECIPE_PREFIX);
  }

  @ConfigDescription("Bones around a damaged armor piece mend it at the table, and mended pieces strengthen Marrow Armor.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Durability each bone restores at levels 1, 2 and 3.", impact = "Higher values mend more per bone.")
    int[] repairPerBoneByLevel = {12, 20, 32};
    @ConfigDoc(value = "Marrow Armor bonus written on a mended piece at levels 1, 2 and 3.", impact = "Higher values make mended pieces absorb more.")
    double[] marrowByLevel = {0.05D, 0.1D, 0.15D};
    @ConfigDoc(value = "Share of a hit one full point of bonus takes off, standing in for Marrow Armor's own absorb.", impact = "Higher values make the bonus count for more.")
    double marrowShare = 0.25D;
    @ConfigDoc(value = "Most of a hit the mended pieces together take off.", impact = "Higher values let a full mended set absorb more.")
    double mostReduction = 0.15D;
  }
}
