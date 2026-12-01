package art.arcane.adapt.engine.potion;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.item.BrewingRecipe;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.platform.GameVersion;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BrewingStandRef;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Gunpowder and dragon's breath over potions with no base potion, such as Adapt's own brews. From 26.3 a stand only
 * starts a brew one of the game's brewing recipes matches, and those name a base potion, so Adapt brews these bottle
 * upgrades itself. Before 26.3 the stand brews them and {@link BrewingManager#onBrew} upgrades the bottles.
 */
enum BottleUpgrade {
  SPLASH(Id.minecraft("gunpowder"), Potions.Type.REGULAR, Potions.Type.SPLASH),
  LINGERING(Id.minecraft("dragon_breath"), Potions.Type.SPLASH, Potions.Type.LINGERING);

  private static final GameVersion RECIPE_BREWING = new GameVersion(26, 3, 0);
  private static final int BREWING_TICKS = 400;
  private static final int FUEL_COST = 1;

  private final Id ingredient;
  private final Potions.Type from;
  private final Potions.Type to;
  private final Id id;

  BottleUpgrade(Id ingredient, Potions.Type from, Potions.Type to) {
    this.ingredient = ingredient;
    this.from = from;
    this.to = to;
    this.id = Id.adapt("brewing-bottle-" + name().toLowerCase(Locale.ROOT));
  }

  /** The upgrade the stand's ingredient calls for, or null when the game brews the stand or no bottle needs it. */
  static @Nullable BottleUpgrade of(BrewingStandRef stand) {
    ItemRef reagent = stand.ingredient();
    if (reagent.isEmpty() || !AdaptCore.platform().host().gameVersion().isAtLeast(RECIPE_BREWING)) {
      return null;
    }
    for (BottleUpgrade upgrade : values()) {
      if (upgrade.ingredient.equals(reagent.type()) && upgrade.applies(stand)) {
        return upgrade;
      }
    }
    return null;
  }

  Id id() {
    return id;
  }

  /** The recipe the upgrade brews and announces as, with plain bottles standing for the ones it takes. */
  BrewingRecipe recipe() {
    return new BrewingRecipe(id, ingredient, Potions.of(from).build(), Potions.of(to).build(), BREWING_TICKS, FUEL_COST);
  }

  BrewingTask.Bottles bottles() {
    return new BrewingTask.Bottles(this::takes, (ItemRef bottle) -> bottle.copyAs(to.material()));
  }

  private boolean applies(BrewingStandRef stand) {
    boolean any = false;
    for (int slot = 0; slot < BrewingStandRef.BOTTLE_SLOTS; slot++) {
      ItemRef bottle = stand.bottle(slot);
      if (hasBase(bottle)) {
        return false;
      }
      any |= takes(bottle);
    }
    return any;
  }

  private boolean takes(ItemRef bottle) {
    return !bottle.isEmpty() && from.material().equals(bottle.type())
        && bottle.potionContents().map((PotionContents contents) -> contents.potion() == null).orElse(false);
  }

  private static boolean hasBase(ItemRef bottle) {
    return !bottle.isEmpty()
        && bottle.potionContents().map((PotionContents contents) -> contents.potion() != null).orElse(false);
  }
}
