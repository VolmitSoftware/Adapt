package art.arcane.adapt.content.adaptation.seaborrne.upgraded;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.mutation.MutationTool;
import art.arcane.adapt.api.mutation.ToolUse;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneShrines;
import art.arcane.adapt.content.item.ToolItems;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * Leviathan's Tide Shrine: a right-click on a block face underwater sets a shrine there, paid with a nautilus shell; a
 * right-click on one of your shrines picks it.
 */
public final class TideShrine extends MutationTool<CustomItem.Plain> {
  public static final Id ID = Id.adapt("seaborne/tool/tide_shrine");
  private static final DataKey<String> CHOSEN_KEY = DataKey.adapt("seaborne_tide_shrine_chosen", DataCodecs.STRING);
  public static final CustomItem.Definition<CustomItem.Plain> ITEM =
      ToolItems.plain(ID, Id.minecraft("conduit")).build();

  private final Leviathan leviathan;

  public TideShrine(Leviathan leviathan) {
    super(ITEM, leviathan, 1);
    this.leviathan = leviathan;
  }

  @Override
  public List<RecipeSpec> recipes() {
    return List.of(RecipeSpec.shaped(ID, List.of("PLP", "LNL", "PLP"), Map.of(
        'P', Ingredient.of(Id.minecraft("prismarine")),
        'L', Ingredient.of(Id.minecraft("sea_lantern")),
        'N', Ingredient.of(Id.minecraft("nautilus_shell"))), create(CustomItem.Plain.INSTANCE)).withRequiredLevel(1));
  }

  @Override
  public void use(ToolUse use) {
    if (!use.rightClick() || use.block() == null || use.face() == null) {
      return;
    }
    SeaborneShrines.Shrine picked = leviathan.shrineAt(use.block());
    if (picked != null && picked.owner().equals(use.player().uuid())) {
      choose(use.player(), picked);
      return;
    }
    leviathan.placeShrine(use.player(), use.block().relative(use.face()), use.level());
  }

  /** Remembers {@code shrine} as the player's pick, on the player so it survives restarts. */
  static void choose(PlayerRef player, SeaborneShrines.Shrine shrine) {
    player.data().set(CHOSEN_KEY, key(shrine));
  }

  /** The shrine the player last picked or placed with the Tide Shrine, while it still stands in their list; else null. */
  public static @Nullable SeaborneShrines.Shrine chosen(PlayerRef player) {
    String chosen = player.data().get(CHOSEN_KEY);
    Leviathan leviathan = AdaptApi.content().adaptation(Leviathan.ID).filter(Leviathan.class::isInstance)
        .map(Leviathan.class::cast).orElse(null);
    if (chosen == null || leviathan == null) {
      return null;
    }
    for (SeaborneShrines.Shrine shrine : leviathan.shrinesOf(player)) {
      if (chosen.equals(key(shrine))) {
        return shrine;
      }
    }
    return null;
  }

  private static String key(SeaborneShrines.Shrine shrine) {
    return shrine.world() + ":" + shrine.x() + ":" + shrine.y() + ":" + shrine.z();
  }
}
