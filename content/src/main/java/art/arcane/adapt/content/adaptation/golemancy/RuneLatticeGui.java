package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.golem.GolemRune;
import art.arcane.adapt.content.golem.gui.GolemElement;
import art.arcane.adapt.content.golem.gui.GolemGuiItems;
import art.arcane.adapt.content.golem.gui.GolemGuiSupport;
import art.arcane.adapt.content.golem.gui.GolemLayout;
import art.arcane.adapt.content.golem.gui.GolemTheme;
import art.arcane.adapt.content.golem.gui.GolemWindow;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuLayout;
import art.arcane.adapt.platform.menu.MenuRole;
import art.arcane.adapt.platform.menu.MenuSkin;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** The rune lattice window over anything that holds runes in slots. */
public final class RuneLatticeGui {
  static final String SKIN = "golemancy:lattice";
  static final int ROWS = 1;
  static final int LATTICE_ROW = 0;

  private RuneLatticeGui() {
  }

  /**
   * What the window edits. {@link #runes()} lists the held runes in slot order without gaps; {@link #set} with a rune puts it at
   * {@code index} (at most the held count) and with null takes the rune at {@code index} out, true when the holder changed.
   */
  public interface RuneHolder {
    int slots();

    List<GolemRune> runes();

    boolean set(int index, @Nullable GolemRune rune);
  }

  public static void open(PlayerRef player, RuneHolder holder) {
    Objects.requireNonNull(holder);
    if (player == null || !player.isOnline()) {
      return;
    }
    if (!AdaptApi.scheduler().owns(player)) {
      AdaptApi.scheduler().runEntity(player, () -> open(player, holder));
      return;
    }
    Text.renderFor(player.uuid(), () -> {
      GolemWindow window = new GolemWindow(player);
      GolemTheme.apply(window, "golemancy-roster");
      window.setViewportHeight(ROWS);
      window.setFreePlayerInventory(true);
      window.setLayout(MenuLayout.GRID);
      window.setSkin(SKIN);
      List<GolemRune> held = List.copyOf(holder.runes());
      int slots = Math.max(held.size(), holder.slots());
      for (int index = 0; index < slots; index++) {
        window.setElement(GolemLayout.centeredPosition(index, slots), LATTICE_ROW, slotElement(player, holder, held, index));
      }
      window.setTitle(Text.key("adapt.golemancy.rune_lattice.title").resolve());
      window.open();
    });
  }

  private static GolemElement slotElement(PlayerRef player, RuneHolder holder, List<GolemRune> held, int index) {
    if (index < held.size()) {
      GolemRune rune = held.get(index);
      ItemRef item = GolemItems.rune(rune);
      GolemElement element = new GolemElement("rune-lattice-" + index).setItem(item);
      for (String line : item.lore()) {
        element.addLore(line);
      }
      return element.setDescription(element.getLore())
          .addLore(TextFormat.GRAY + Text.key("adapt.golemancy.gui.rune_remove").resolve())
          .setCell(new MenuSkin.Cell(MenuSkin.Role.SOCKET, MenuSkin.Tone.PLAIN, ""))
          .onLeftClick(clicked -> take(player, holder, index, rune))
          .setRole(MenuRole.ACTION)
          .setActionLabel(ClickKind.LEFT, Text.key("adapt.golemancy.gui.rune_remove").resolve());
    }
    if (index < holder.slots()) {
      String label = Text.key("adapt.golemancy.rune_lattice.slot_empty").resolve();
      return GolemTheme.element("rune-lattice-" + index, Id.minecraft("magenta_stained_glass_pane"), "gui", "golemancy", "slots", "rune_empty")
          .setName(TextFormat.LIGHT_PURPLE + label)
          .setCell(new MenuSkin.Cell(MenuSkin.Role.SOCKET, MenuSkin.Tone.PLAIN, "rune"))
          .onLeftClick(clicked -> insert(player, holder, held.size()))
          .setRole(MenuRole.ACTION)
          .setActionLabel(ClickKind.LEFT, label);
    }
    return GolemTheme.element("rune-lattice-" + index, Id.minecraft("black_stained_glass_pane"), "gui", "golemancy", "slots", "rune_locked")
        .setName(TextFormat.RED + Text.key("adapt.golemancy.rune_lattice.slot_locked").resolve())
        .setCell(new MenuSkin.Cell(MenuSkin.Role.SHOW, MenuSkin.Tone.PLAIN, "lock"))
        .setRole(MenuRole.INFO);
  }

  private static void insert(PlayerRef player, RuneHolder holder, int at) {
    ItemRef cursor = player.inventory().cursor();
    Optional<GolemRune> rune = GolemItems.runeOf(cursor);
    if (rune.isEmpty()) {
      GolemGuiSupport.warn(player, Text.key("adapt.golemancy.message.rune_needed"));
    } else if (holder.set(at, rune.get())) {
      cursor.setAmount(cursor.amount() - 1);
      player.inventory().setCursor(cursor.amount() > 0 ? cursor : AdaptApi.platform().host().items().empty());
      player.saveData();
      GolemGuiSupport.notify(player, Text.key("adapt.golemancy.message.rune_slotted").with("aspect", rune.get().aspect().displayName()));
    }
    open(player, holder);
  }

  private static void take(PlayerRef player, RuneHolder holder, int index, GolemRune rune) {
    if (holder.set(index, null)) {
      GolemGuiItems.toPlayer(player, GolemItems.rune(rune), player.location());
      AdaptApi.scheduler().runEntity(player, player::saveData);
      GolemGuiSupport.notify(player, Text.key("adapt.golemancy.message.rune_removed").with("aspect", rune.aspect().displayName()));
    }
    open(player, holder);
  }
}
