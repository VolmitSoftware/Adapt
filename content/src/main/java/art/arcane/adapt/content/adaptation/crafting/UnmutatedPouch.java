package art.arcane.adapt.content.adaptation.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.menu.MenuEntry;
import art.arcane.adapt.content.menu.MenuSheet;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuLayout;
import art.arcane.adapt.platform.menu.MenuPaging;
import art.arcane.adapt.platform.menu.MenuRole;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * Withdraw-only pages over what an ability stores for a player, shown whether or not the ability is still owned, so
 * a stored ledger stays reachable after unmutate until it is empty. Nothing here ever adds to a store: a click asks
 * the page's withdraw function to remove a stack that fits the inventory and hands over only what it removed.
 */
public final class UnmutatedPouch {
  private static final int ITEM_ROWS = 4;
  private static final int PER_PAGE = ITEM_ROWS * MenuSheet.WIDTH;
  private static final Map<String, Page> PAGES = new ConcurrentSkipListMap<>();

  private UnmutatedPouch() {
  }

  /**
   * Registers {@code ability}'s page, replacing an earlier one. {@code contents} lists what the player has stored,
   * one entry per kind with its full count; {@code withdraw} removes up to the given stack's amount from the store
   * and returns how many it removed.
   */
  public static void page(Id ability, Function<PlayerRef, List<ItemRef>> contents,
                          BiFunction<PlayerRef, ItemRef, Integer> withdraw) {
    PAGES.put(ability.toString(), new Page(ability, contents, withdraw));
  }

  /** Abilities whose page holds something for {@code player}, in id order. */
  public static List<Id> pages(PlayerRef player) {
    List<Id> shown = new ArrayList<>();
    for (Page page : PAGES.values()) {
      if (!stored(page, player).isEmpty()) {
        shown.add(page.ability);
      }
    }
    return shown;
  }

  /**
   * Moves one stack of {@code item}'s kind out of {@code ability}'s store into the inventory, at most what fits now;
   * returns how many were handed over.
   */
  public static int withdraw(PlayerRef player, Id ability, ItemRef item) {
    Page page = PAGES.get(ability.toString());
    if (page == null || item == null || item.isEmpty()) {
      return 0;
    }
    int wanted = Math.min(item.amount(), item.maxStackSize());
    int fits = wanted - player.inventory().remainingAfterAdd(item.copyWithAmount(wanted));
    if (fits <= 0) {
      return 0;
    }
    Integer answered = page.withdraw.apply(player, item.copyWithAmount(fits));
    int removed = answered == null ? 0 : Math.max(0, Math.min(fits, answered));
    if (removed == 0) {
      return 0;
    }
    for (ItemRef leftover : player.inventory().addItem(item.copyWithAmount(removed))) {
      if (leftover != null && !leftover.isEmpty()) {
        player.world().dropItemNaturally(player.location().position(), leftover);
      }
    }
    return removed;
  }

  /** {@code ability}'s page for {@code player}; null when it is not registered or holds nothing. */
  public static @Nullable ChestMenu menu(PlayerRef player, Id ability, int page) {
    Page registered = PAGES.get(ability.toString());
    if (registered == null) {
      return null;
    }
    List<ItemRef> stored = stored(registered, player);
    if (stored.isEmpty()) {
      return null;
    }
    MenuPaging paging = MenuSheet.paging(page, stored.size(), PER_PAGE);
    int start = paging.page() * PER_PAGE;
    int end = Math.min(stored.size(), start + PER_PAGE);
    int itemRows = Math.max(1, (end - start + MenuSheet.WIDTH - 1) / MenuSheet.WIDTH);
    MenuSheet sheet = MenuSheet.themed(itemRows + 1).layout(MenuLayout.LIST).theme(Id.adapt("crafting"))
        .title(title(ability))
        .pager(itemRows, paging, player, (MenuClick click, int turned) -> refresh(click, ability, turned))
        .closer(itemRows, player);
    for (int index = start; index < end; index++) {
      int shown = index - start;
      ItemRef item = stored.get(index);
      int count = item.amount();
      int current = paging.page();
      sheet.set((shown % MenuSheet.WIDTH) - (MenuSheet.WIDTH / 2), shown / MenuSheet.WIDTH, MenuEntry.of(item.type())
          .name(TextFormat.WHITE + item.displayName())
          .lore(TextFormat.GRAY + "x" + count)
          .value(String.valueOf(count))
          .role(MenuRole.ENTRY)
          .on(ClickKind.LEFT, (MenuClick click) -> {
            withdraw(player, ability, item);
            refresh(click, ability, current);
          }));
    }
    return sheet.build();
  }

  /** Opens {@code ability}'s page; false when there is nothing to show. */
  public static boolean open(PlayerRef player, Id ability) {
    ChestMenu shown = menu(player, ability, 0);
    if (shown == null) {
      return false;
    }
    AdaptApi.platform().menus().open(player, shown);
    return true;
  }

  private static void refresh(MenuClick click, Id ability, int page) {
    ChestMenu next = menu(click.viewer(), ability, page);
    if (next == null) {
      MenuSheet.close(click);
    } else {
      click.session().update(next);
    }
  }

  private static List<ItemRef> stored(Page page, PlayerRef player) {
    List<ItemRef> listed = page.contents.apply(player);
    List<ItemRef> kept = new ArrayList<>();
    if (listed == null) {
      return kept;
    }
    for (ItemRef item : listed) {
      if (item != null && !item.isEmpty() && item.amount() > 0) {
        kept.add(item);
      }
    }
    return kept;
  }

  private static String title(Id ability) {
    if (!AdaptApi.isRunning()) {
      return ability.path();
    }
    return AdaptApi.content().adaptation(ability).map(Adaptation::getDisplayName).orElse(ability.path());
  }

  private record Page(Id ability, Function<PlayerRef, List<ItemRef>> contents,
                      BiFunction<PlayerRef, ItemRef, Integer> withdraw) {
  }
}
