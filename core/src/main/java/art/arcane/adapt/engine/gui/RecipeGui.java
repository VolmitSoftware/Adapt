package art.arcane.adapt.engine.gui;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.client.view.RecipeView;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.catalog.GuiMessages;
import art.arcane.adapt.platform.RegistryKind;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.MenuLayout;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.common.inventorygui.GuiElement;
import art.arcane.adapt.util.common.inventorygui.GuiFrame;
import art.arcane.adapt.util.common.inventorygui.GuiWindow;
import art.arcane.adapt.util.common.misc.MenuSounds;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static art.arcane.volmlib.util.localization.MessageArgument.trusted;

/**
 * An adaptation's recipes in a chest menu, for players with neither the client mod nor the pack: each recipe drawn as
 * the guide draws one, paged. A slot that takes several items shows the first and names the others below it; a recipe
 * above the viewer's level shows dimmed with the level that unlocks it.
 */
public final class RecipeGui {
  private RecipeGui() {
  }

  /**
   * Opens page {@code page} of {@code recipes} under {@code header}, themed for {@code skill}; recipes above
   * {@code level} show locked, and a recipe's result names its entry in {@code conditions}. Back runs {@code back}.
   */
  public static void open(PlayerRef player, Skill<?> skill, String tag, GuiElement header, List<RecipeView> recipes,
                          Map<RecipeView, String> conditions, int level, int page, Runnable back) {
    MenuSounds.play(player, MenuSounds.Action.OPEN);
    GuiFrame.Layout<GuideMenus.Piece> layout = GuideMenus.recipes(recipes);
    int current = layout.clampedPage(page);
    GuiWindow window = new GuiWindow(player);
    GuiFrame.apply(window, tag, layout.bodyRows());
    window.setLayout(MenuLayout.GRID).setTheme(SkillCards.theme(skill));
    GuiFrame.subject(window, header);
    GuiFrame.body(window, layout.page(current), (GuiFrame.Cell<GuideMenus.Piece> cell) -> {
      RecipeView recipe = recipes.get(cell.group());
      GuiElement element = noted(GuideGui.piece(skill, cell), cell.item(), recipe, note(cell.item(), recipe, level));
      String condition = conditions.get(recipe);
      return condition != null && cell.item().kind() == GuideMenus.Kind.RESULT
          ? element.addLore(TextFormat.YELLOW + condition) : element;
    });
    GuiFrame.back(window, back);
    GuiFrame.pager(window, current, layout.pageCount(), recipes.size(),
        (int target) -> open(player, skill, tag, header, recipes, conditions, level, target, back));
    window.setTitle(AdaptLanguage.text(GuiMessages.PACK_RECIPES));
    window.open();
  }

  /** What an item slot adds for a viewer at {@code level}: locked above it, otherwise the other items the slot takes. */
  record Note(boolean locked, List<RecipeView.Item> others) {
    static final Note NONE = new Note(false, List.of());
  }

  static Note note(GuideMenus.Piece piece, RecipeView recipe, int level) {
    if (piece.kind() == GuideMenus.Kind.ARROW || piece.item().empty()) {
      return Note.NONE;
    }
    if (recipe.requiredLevel() > level) {
      return new Note(true, List.of());
    }
    return new Note(false, piece.item().alternatives());
  }

  /** A locked slot's name dimmed with the level that unlocks it; a slot that takes other items naming them below. */
  private static GuiElement noted(GuiElement element, GuideMenus.Piece piece, RecipeView recipe, Note note) {
    if (note.locked()) {
      return element.setName(TextFormat.DARK_GRAY + name(piece.item()))
          .addLore(TextFormat.GRAY + AdaptLanguage.text(GuiMessages.PACK_UNLOCKS_AT, trusted("level", recipe.requiredLevel())));
    }
    if (note.others().isEmpty()) {
      return element;
    }
    List<String> names = new ArrayList<>(note.others().size());
    for (RecipeView.Item other : note.others()) {
      names.add(name(other));
    }
    return element.addLore(LoreLists.lines(TextFormat.GRAY.toString(), names));
  }

  /** The item's own name, or the default name of its material. */
  private static String name(RecipeView.Item item) {
    if (!item.name().isEmpty()) {
      return item.name();
    }
    Id type = Id.parse(item.icon().itemId());
    AdaptCore core = AdaptCore.current();
    if (core == null || !core.getPlatform().host().registries().exists(RegistryKind.ITEM, type)) {
      return type.path();
    }
    return TextFormat.strip(core.getPlatform().host().items().create(type).displayName());
  }
}
