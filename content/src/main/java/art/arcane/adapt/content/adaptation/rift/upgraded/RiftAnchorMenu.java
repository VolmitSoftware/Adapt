package art.arcane.adapt.content.adaptation.rift.upgraded;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.rift.RiftAnchors;
import art.arcane.adapt.content.menu.MenuEntry;
import art.arcane.adapt.content.menu.MenuSheet;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuHint;
import art.arcane.adapt.platform.menu.MenuLayout;
import art.arcane.adapt.platform.menu.MenuPaging;
import art.arcane.adapt.platform.menu.MenuRole;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;


/**
 * The owner's anchors, two to a row and ten to a page, each followed by its send and remove buttons. From an anchor
 * ({@code here}), each other anchor travels, opens its container or takes this anchor's items; from a Rift Eye they
 * only travel. Waystones can be removed here; anchor blocks are removed by breaking them.
 */
final class RiftAnchorMenu {
  static final Id THEME = Id.adapt("rift");
  private static final Id LODESTONE = Id.minecraft("lodestone");
  private static final Id WAYSTONE = Id.minecraft("compass");
  private static final Id SEND = Id.minecraft("hopper");
  private static final Id REMOVE = Id.minecraft("barrier");
  private static final int ANCHOR_ROWS = 5;
  private static final int[] ANCHOR_POSITIONS = {-4, 2};
  private static final int PER_PAGE = ANCHOR_ROWS * ANCHOR_POSITIONS.length;

  private RiftAnchorMenu() {
  }

  static void open(PocketRealm realm, PlayerRef player, @Nullable RiftAnchors.Anchor here, List<RiftAnchors.Anchor> anchors,
                   int level) {
    AdaptApi.platform().menus().open(player, menu(realm, player, here, anchors, level, 0));
  }

  static ChestMenu menu(PocketRealm realm, PlayerRef player, @Nullable RiftAnchors.Anchor here,
                        List<RiftAnchors.Anchor> anchors, int level, int page) {
    MenuPaging paging = MenuSheet.paging(page, anchors.size(), PER_PAGE);
    int start = paging.page() * PER_PAGE;
    int end = Math.min(anchors.size(), start + PER_PAGE);
    int anchorRows = paging.pages() > 1 ? ANCHOR_ROWS : Math.max(1, (end - start + 1) / ANCHOR_POSITIONS.length);
    MenuSheet sheet = MenuSheet.themed(anchorRows + (paging.pages() > 1 ? 1 : 0)).layout(MenuLayout.LIST).theme(THEME)
        .title(Text.key("adapt.tool.rift.anchor.title").resolve(player))
        .pager(anchorRows, paging, player, (MenuClick click, int turned) ->
            click.session().update(menu(realm, player, here, anchors, level, turned)));
    if (anchors.isEmpty()) {
      sheet.set(0, 0, MenuEntry.of(Id.minecraft("paper"))
          .name(TextFormat.GRAY + Text.key("adapt.tool.rift.anchor.empty").resolve(player)).role(MenuRole.INFO));
    }
    for (int index = start; index < end; index++) {
      int shown = index - start;
      int row = shown / ANCHOR_POSITIONS.length;
      int position = ANCHOR_POSITIONS[shown % ANCHOR_POSITIONS.length];
      place(sheet, row, position, realm, player, here, anchors, index, level, paging.page());
    }
    return sheet.build();
  }

  /** The anchor at {@code position}, then its send and remove buttons to its right where they apply. */
  private static void place(MenuSheet sheet, int row, int position, PocketRealm realm, PlayerRef player,
                            @Nullable RiftAnchors.Anchor here, List<RiftAnchors.Anchor> anchors, int index, int level,
                            int page) {
    RiftAnchors.Anchor anchor = anchors.get(index);
    String name = anchor.blockless() ? anchor.name()
        : Text.key("adapt.tool.rift.anchor.entry").withMarkup("number", String.valueOf(index + 1)).resolve(player);
    sheet.set(position, row, entry(realm, player, here, anchor, name, level));
    if (anchor.equals(here)) {
      return;
    }
    if (here != null && !anchor.blockless() && realm.reaches(player, anchor, level)) {
      sheet.set(position + 1, row, MenuEntry.of(SEND)
          .name(TextFormat.GREEN + Text.key("adapt.tool.rift.anchor.send").resolve(player))
          .lore(TextFormat.GRAY + name)
          .role(MenuRole.ENTRY)
          .section(name)
          .on(ClickKind.LEFT, (MenuClick click) -> {
            MenuSheet.close(click);
            realm.send(player, here, anchor);
          }));
    }
    if (anchor.blockless()) {
      String remove = Text.key("adapt.tool.rift.anchor.remove").resolve(player);
      sheet.set(position + 2, row, MenuEntry.of(REMOVE)
          .name(TextFormat.RED + remove)
          .lore(TextFormat.GRAY + name)
          .role(MenuRole.ENTRY)
          .section(name)
          .hint(MenuHint.destructive(remove))
          .on(ClickKind.LEFT, (MenuClick click) -> {
            List<RiftAnchors.Anchor> left = new ArrayList<>(anchors);
            if (realm.removeWaystone(player, anchor)) {
              left.remove(anchor);
            }
            click.session().update(menu(realm, player, here, left, level, page));
          }));
    }
  }

  private static MenuEntry entry(PocketRealm realm, PlayerRef player, @Nullable RiftAnchors.Anchor here,
                                 RiftAnchors.Anchor anchor, String name, int level) {
    WorldRef world = anchor.world();
    String place = (world == null ? "?" : world.name()) + " " + anchor.x() + ", " + anchor.y() + ", " + anchor.z();
    MenuEntry element = MenuEntry.of(anchor.blockless() ? WAYSTONE : LODESTONE)
        .name(TextFormat.AQUA + name)
        .lore(TextFormat.GRAY + place)
        .role(MenuRole.ENTRY)
        .section(name)
        .value(place);
    if (anchor.equals(here)) {
      return element.glint(true).value(Text.key("adapt.tool.rift.anchor.here_short").resolve(player))
          .lore(TextFormat.GREEN + Text.key("adapt.tool.rift.anchor.here").resolve(player));
    }
    if (!realm.reaches(player, anchor, level)) {
      return element.lore(TextFormat.RED + Text.key("adapt.tool.rift.anchor.other_dimension").withMarkup("level", String.valueOf(realm.getConfig().crossDimensionLevel)).resolve(player));
    }
    String travel = Text.key("adapt.tool.rift.anchor.travel").resolve(player);
    element.on(ClickKind.LEFT, (MenuClick click) -> {
      MenuSheet.close(click);
      realm.travel(player, anchor);
    }).label(ClickKind.LEFT, travel).lore(TextFormat.GREEN + travel);
    if (here == null || anchor.blockless()) {
      return element;
    }
    String open = Text.key("adapt.tool.rift.anchor.open").resolve(player);
    return element
        .on(ClickKind.RIGHT, (MenuClick click) -> {
          MenuSheet.close(click);
          realm.openContainer(player, here, anchor);
        })
        .label(ClickKind.RIGHT, open)
        .lore(TextFormat.GREEN + open);
  }
}
