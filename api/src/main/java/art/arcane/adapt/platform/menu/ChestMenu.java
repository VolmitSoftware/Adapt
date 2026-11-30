package art.arcane.adapt.platform.menu;

import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * Immutable chest menu: title, 1 to 6 rows of 9 slots, buttons by slot and an optional close
 * callback. Rendered by {@link MenuHost}; Bukkit renders it through inventorygui-style chest windows,
 * modded through a vanilla chest container. {@code layout}, {@code paging}, {@code breadcrumb} and {@code theme} only describe the
 * menu to clients that draw it natively; chests ignore them.
 */
@ApiStatus.AvailableSince("1.0.0")
public final class ChestMenu {
  /** Slots per row. */
  public static final int COLUMNS = 9;
  /** Most rows a chest menu can have. */
  public static final int MAX_ROWS = 6;
  private static final int MAIN_INVENTORY_SLOTS = 27;
  private static final int HOTBAR_SLOTS = 9;

  private final String title;
  private final int rows;
  private final Map<Integer, MenuButton> buttons;
  private final Consumer<MenuSession> onClose;
  private final boolean freePlayerInventory;
  private final InventoryShift inventoryShift;
  private final MenuLayout layout;
  private final MenuPaging paging;
  private final List<String> breadcrumb;
  private final Id theme;
  private final MenuSkin skin;

  private ChestMenu(Builder builder) {
    this.title = builder.title;
    this.rows = builder.rows;
    this.buttons = Collections.unmodifiableMap(new TreeMap<>(builder.buttons));
    this.onClose = builder.onClose;
    this.freePlayerInventory = builder.freePlayerInventory;
    this.inventoryShift = builder.inventoryShift;
    this.layout = builder.layout;
    this.paging = builder.paging;
    this.breadcrumb = builder.breadcrumb;
    this.theme = builder.theme;
    this.skin = builder.skin;
  }

  /** Starts a menu with the window title and 1 to {@value #MAX_ROWS} rows. */
  public static Builder builder(String title, int rows) {
    return new Builder(title, rows);
  }

  /** Slot index of a row and column, both from 0; throws {@link IllegalArgumentException} outside the largest chest. */
  public static int slot(int row, int column) {
    if (row < 0 || row >= MAX_ROWS || column < 0 || column >= COLUMNS) {
      throw new IllegalArgumentException("row/column out of range: " + row + "," + column);
    }
    return (row * COLUMNS) + column;
  }

  /**
   * The viewer's inventory slot under window slot {@code windowSlot} of a chest window with {@code rows} rows, numbered
   * as {@code PlayerInventoryRef} numbers them (0-8 hotbar, 9-35 main), or -1 for a slot that is not the viewer's.
   */
  public static int playerInventorySlot(int windowSlot, int rows) {
    int below = windowSlot - (rows * COLUMNS);
    if (below < 0 || below >= MAIN_INVENTORY_SLOTS + HOTBAR_SLOTS) {
      return -1;
    }
    return below < MAIN_INVENTORY_SLOTS ? below + HOTBAR_SLOTS : below - MAIN_INVENTORY_SLOTS;
  }

  /** The window title. */
  public String title() {
    return title;
  }

  /** Row count, 1 to {@value #MAX_ROWS}. */
  public int rows() {
    return rows;
  }

  /** Slot count, {@code rows() * 9}. */
  public int size() {
    return rows * COLUMNS;
  }

  /** Buttons by slot, in slot order. */
  public Map<Integer, MenuButton> buttons() {
    return buttons;
  }

  /** The button in the slot, or null for an empty slot. */
  public MenuButton button(int slot) {
    return buttons.get(slot);
  }

  /**
   * Runs once when the window closes, whether the viewer closed it or {@link MenuSession#close()} did; null for
   * none. A re-render through {@link MenuSession#update} does not run it.
   */
  public Consumer<MenuSession> onClose() {
    return onClose;
  }

  /**
   * True when the viewer may pick up, place and swap items in their own inventory rows while the menu is open,
   * so an item can be carried on the cursor onto a menu button (read it with {@code PlayerInventoryRef#cursor()}).
   * Shift-clicks there reach {@link #inventoryShift()} when the menu has one and are refused otherwise; drags stay
   * refused, and the menu's own slots never move.
   */
  public boolean freePlayerInventory() {
    return freePlayerInventory;
  }

  /**
   * Runs when the viewer shift-clicks a stack in their own inventory while the menu is open, or null for none. Without
   * one, such shift-clicks are refused like any other. See {@link InventoryShift}.
   */
  public InventoryShift inventoryShift() {
    return inventoryShift;
  }

  /** How native clients arrange the menu, or null to let them infer it. */
  public MenuLayout layout() {
    return layout;
  }

  /** The page this menu shows, or null when it has one page. */
  public MenuPaging paging() {
    return paging;
  }

  /** Names of the menus above this one, outermost first. */
  public List<String> breadcrumb() {
    return breadcrumb;
  }

  /** The skill whose page theme dresses the menu on clients that draw it, or null for Adapt's plain book. */
  public Id theme() {
    return theme;
  }

  /**
   * The themed layout clients draw over the chest, or null for none. A skinned menu always opens as a real chest, so
   * clients that draw native panels draw the skin over the container instead.
   */
  public MenuSkin skin() {
    return skin;
  }

  /** A builder holding everything in this menu, for building a changed copy. */
  public Builder toBuilder() {
    Builder builder = new Builder(title, rows);
    builder.buttons.putAll(buttons);
    builder.onClose = onClose;
    builder.freePlayerInventory = freePlayerInventory;
    builder.inventoryShift = inventoryShift;
    builder.layout = layout;
    builder.paging = paging;
    builder.breadcrumb = breadcrumb;
    builder.theme = theme;
    builder.skin = skin;
    return builder;
  }

  /** Collects buttons and options for a {@link ChestMenu}. Not thread-safe. */
  public static final class Builder {
    private final String title;
    private final int rows;
    private final TreeMap<Integer, MenuButton> buttons = new TreeMap<>();
    private Consumer<MenuSession> onClose;
    private boolean freePlayerInventory;
    private InventoryShift inventoryShift;
    private MenuLayout layout;
    private MenuPaging paging;
    private List<String> breadcrumb = List.of();
    private Id theme;
    private MenuSkin skin;

    private Builder(String title, int rows) {
      this.title = Objects.requireNonNull(title, "title");
      if (rows < 1 || rows > MAX_ROWS) {
        throw new IllegalArgumentException("rows must be 1.." + MAX_ROWS + ": " + rows);
      }
      this.rows = rows;
    }

    /** Puts the button in the slot, replacing any there; throws {@link IllegalArgumentException} outside the menu. */
    public Builder set(int slot, MenuButton button) {
      if (slot < 0 || slot >= rows * COLUMNS) {
        throw new IllegalArgumentException("slot " + slot + " outside 0.." + ((rows * COLUMNS) - 1));
      }
      buttons.put(slot, Objects.requireNonNull(button, "button"));
      return this;
    }

    /** {@link #set(int, MenuButton)} by row and column. */
    public Builder set(int row, int column, MenuButton button) {
      return set(slot(row, column), button);
    }

    /** Empties the slot. */
    public Builder clear(int slot) {
      buttons.remove(slot);
      return this;
    }

    /** Fills every empty slot with the button. */
    public Builder fill(MenuButton button) {
      for (int slot = 0; slot < rows * COLUMNS; slot++) {
        buttons.putIfAbsent(slot, button);
      }
      return this;
    }

    /** Sets the close callback; see {@link ChestMenu#onClose()}. */
    public Builder onClose(Consumer<MenuSession> callback) {
      this.onClose = callback;
      return this;
    }

    /** Sets whether the viewer may move items in their own inventory; see {@link ChestMenu#freePlayerInventory()}. */
    public Builder freePlayerInventory(boolean free) {
      this.freePlayerInventory = free;
      return this;
    }

    /** Sets the inventory shift-click handler; see {@link ChestMenu#inventoryShift()}. Null clears it. */
    public Builder onInventoryShift(InventoryShift handler) {
      this.inventoryShift = handler;
      return this;
    }

    /** Sets the native layout; see {@link ChestMenu#layout()}. */
    public Builder layout(MenuLayout newLayout) {
      this.layout = newLayout;
      return this;
    }

    /** Sets the page description; see {@link ChestMenu#paging()}. */
    public Builder paging(MenuPaging newPaging) {
      this.paging = newPaging;
      return this;
    }

    /** Sets the names of the parent menus, outermost first; null clears them. */
    public Builder breadcrumb(List<String> crumbs) {
      this.breadcrumb = crumbs == null ? List.of() : List.copyOf(crumbs);
      return this;
    }

    /** Sets the skill whose theme dresses the menu; see {@link ChestMenu#theme()}. */
    public Builder theme(Id skill) {
      this.theme = skill;
      return this;
    }

    /** Sets the themed layout; see {@link ChestMenu#skin()}. Null clears it. */
    public Builder skin(MenuSkin newSkin) {
      this.skin = newSkin;
      return this;
    }

    /** An immutable menu with the current contents. */
    public ChestMenu build() {
      return new ChestMenu(this);
    }
  }
}
