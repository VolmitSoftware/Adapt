package art.arcane.adapt.content.adaptation.ranged.upgraded;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.mutation.MutationTool;
import art.arcane.adapt.api.mutation.ToolUse;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.item.ToolItems;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;

/**
 * A crafted arrow that fires from any bow as a plain arrow and gives its upgrade's effect only to a holder, and only
 * when the shot spent it (Infinity and creative shots spend nothing).
 */
public abstract class MunitionArrow extends MutationTool<CustomItem.Plain> {
  private static final int MAX_STACK = 64;
  private static final int ARROWS_PER_CRAFT = 4;

  private final Id catalyst;
  private final String nameKey;

  protected MunitionArrow(CustomItem.Definition<CustomItem.Plain> item, Adaptation<?> owner, Id catalyst, String nameKey) {
    super(item, owner, 1);
    this.catalyst = catalyst;
    this.nameKey = nameKey;
  }

  /** The registered arrow {@code id}: fired from bows like a plain arrow. */
  protected static CustomItem.Definition<CustomItem.Plain> item(Id id) {
    return ToolItems.plain(id, RangedProjectiles.ARROW).maxStackSize(MAX_STACK).projectile().build();
  }

  @Override
  public List<RecipeSpec> recipes() {
    List<Ingredient> inputs = new ArrayList<>(ARROWS_PER_CRAFT + 1);
    for (int arrow = 0; arrow < ARROWS_PER_CRAFT; arrow++) {
      inputs.add(Ingredient.of(RangedProjectiles.ARROW));
    }
    inputs.add(Ingredient.of(catalyst));
    ItemRef result = create(CustomItem.Plain.INSTANCE);
    result.setAmount(ARROWS_PER_CRAFT);
    return List.of(RecipeSpec.shapeless(item().id(), inputs, result).withRequiredLevel(1));
  }

  @Override
  public void use(ToolUse use) {
  }

  /**
   * The holder's level when {@code shot} spent one of these arrows from a player, else 0. A holder outside creative
   * whose bow spent nothing is told the arrow needs a bow without Infinity.
   */
  public int spentBy(EntityShootBowEvent shot) {
    if (!(shot.shooter() instanceof PlayerRef player) || !is(shot.consumable())) {
      return 0;
    }
    int level = level(player);
    if (shot.consumeItem()) {
      return level;
    }
    if (level > 0 && player.gameMode() != GameMode.CREATIVE) {
      HudStatus.show(player, TextFormat.RED + Text.key("adapt.tool.ranged.munition.unspent")
          .with("arrow", Text.key(nameKey)).resolve());
    }
    return 0;
  }
}
