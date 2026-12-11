package art.arcane.adapt.platform.menu;

import org.jetbrains.annotations.ApiStatus;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * A themed layout for a chest menu, drawn over the real chest by clients that can: the client mod draws it as its own
 * container screen and the resource pack draws it as a book page. The chest underneath stays a vanilla container, so
 * every item move stays with the server; clients without either see the plain chest. Geometry is in chest cells:
 * column 0 to 8, row 0 to the menu's last row; a skin over a dispenser window ({@link #dispenserStorage}) uses that
 * window's own 3 by 3 grid, slot {@code row * 3 + column}. Cells covered by a {@link Panel} or a {@link Label} should hold no
 * button. Made through {@link #builder}; immutable.
 */
@ApiStatus.AvailableSince("1.0.0")
public final class MenuSkin {
  /** Longest layout or kit id. */
  public static final int MAX_ID = 64;
  /** Columns and rows of a dispenser window, which a storage window of 9 slots opens as. */
  public static final int DISPENSER_SIDE = 3;
  /** Most entries in {@link #data()}. */
  public static final int MAX_DATA = 96;
  /** Longest {@link #data()} value. */
  public static final int MAX_DATA_VALUE = 256;

  private final String id;
  private final String kit;
  private final List<Panel> panels;
  private final List<Label> labels;
  private final Map<Integer, Cell> cells;
  private final List<Field> fields;
  private final String note;
  private final Map<String, String> data;

  private MenuSkin(Builder builder) {
    this.id = builder.id;
    this.kit = builder.kit;
    this.panels = Collections.unmodifiableList(new ArrayList<>(builder.panels));
    this.labels = Collections.unmodifiableList(new ArrayList<>(builder.labels));
    this.cells = Collections.unmodifiableMap(new TreeMap<>(builder.cells));
    this.fields = Collections.unmodifiableList(new ArrayList<>(builder.fields));
    this.note = builder.note;
    this.data = Collections.unmodifiableMap(new TreeMap<>(builder.data));
  }

  /**
   * Starts a skin. {@code id} names the layout ({@code golemancy:golem}); {@code kit} names the theme kit whose art
   * it borrows, a skill id such as {@code golemancy}, or {@code tome} for the plain book.
   */
  public static Builder builder(String id, String kit) {
    return new Builder(id, kit);
  }

  /**
   * The skin of a storage window or container of {@code rows} rows (1 to {@value ChestMenu#MAX_ROWS}): every slot a
   * {@link Role#STORE} well, all inside one panel, under the window's own title.
   */
  public static MenuSkin storage(String id, String kit, int rows) {
    if (rows < 1 || rows > ChestMenu.MAX_ROWS) {
      throw new IllegalArgumentException("rows must be 1.." + ChestMenu.MAX_ROWS + ": " + rows);
    }
    Builder builder = builder(id, kit).panel(0, 0, ChestMenu.COLUMNS, rows, "");
    for (int slot = 0; slot < rows * ChestMenu.COLUMNS; slot++) {
      builder.cell(slot, Cell.of(Role.STORE));
    }
    return builder.build();
  }

  /**
   * The skin of a 9-slot storage window, which opens as a 3 by 3 dispenser window: every slot a {@link Role#STORE}
   * well, all inside one panel on the dispenser's grid, under the window's own title.
   */
  public static MenuSkin dispenserStorage(String id, String kit) {
    Builder builder = builder(id, kit).panel(0, 0, DISPENSER_SIDE, DISPENSER_SIDE, "");
    for (int slot = 0; slot < DISPENSER_SIDE * DISPENSER_SIDE; slot++) {
      builder.cell(slot, Cell.of(Role.STORE));
    }
    return builder.build();
  }

  /** The layout id. */
  public String id() {
    return id;
  }

  /** The theme kit. */
  public String kit() {
    return kit;
  }

  /** Framed groups of cells, in drawing order. */
  public List<Panel> panels() {
    return panels;
  }

  /** Text drawn on the page. */
  public List<Label> labels() {
    return labels;
  }

  /** How each slot is drawn, by slot; a slot not listed is drawn by its button (see {@link Cell#of(MenuButton)}). */
  public Map<Integer, Cell> cells() {
    return cells;
  }

  /**
   * Text entries. Clients that draw the skin natively type into the field in place; the text goes to the
   * {@link MenuHint#text} input of the button in the field's first cell. Everyone else clicks that button.
   */
  public List<Field> fields() {
    return fields;
  }

  /** Plain text at the right end of the title line, such as a count; empty for none. */
  public String note() {
    return note;
  }

  /**
   * Facts for clients that draw this layout with their own screen, by key: which part each slot holds, a health value,
   * and the like. Clients that do not know the layout ignore them. Empty for none.
   */
  public Map<String, String> data() {
    return data;
  }

  /**
   * The title a window wearing this skin shows on a client that draws no skins, which cannot draw the note on the title
   * line: {@code title}, then the note when there is one.
   */
  public String vanillaTitle(String title) {
    return note.isEmpty() ? title : title + " " + note;
  }

  /** The cell for {@code slot}: the declared one, or the one its button implies, or null for an empty slot. */
  public Cell cell(int slot, MenuButton button) {
    Cell declared = cells.get(slot);
    if (declared != null) {
      return declared;
    }
    return button == null ? null : Cell.of(button);
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof MenuSkin skin && id.equals(skin.id) && kit.equals(skin.kit) && panels.equals(skin.panels)
        && labels.equals(skin.labels) && cells.equals(skin.cells) && fields.equals(skin.fields)
        && note.equals(skin.note) && data.equals(skin.data);
  }

  @Override
  public int hashCode() {
    return Objects.hash(id, kit, panels, labels, cells, fields, note, data);
  }

  @Override
  public String toString() {
    return "MenuSkin[id=" + id + ", kit=" + kit + ", panels=" + panels + ", labels=" + labels + ", cells=" + cells + ", fields=" + fields + ", note=" + note + ", data=" + data + "]";
  }

  /**
   * What a slot is to the player. A {@code switch} over this enum needs a default branch: minor releases add constants.
   */
  public enum Role {
    /** Takes an item from the cursor (a core, a rune, a filter): a framed well, drawn even while empty. */
    SOCKET,
    /** Holds something the player can take out by clicking: a framed well. */
    STORE,
    /** Shows a fact; never takes or gives items: drawn flat, without a well. */
    SHOW,
    /** Does something when clicked: drawn as a raised button. */
    BUTTON,
    /** Background: drawn as page, never as a slot. */
    NONE,
    /**
     * Not part of the window as drawn: a run of rows at the bottom whose every cell is absent is left off, the player's
     * inventory moving up under the last row kept. Anywhere else drawn as {@link #NONE}.
     */
    ABSENT
  }

  /** The state a cell or label shows. Same rule for {@code switch} as {@link Role}. */
  public enum Tone {
    PLAIN,
    /** Working, on, healthy. */
    ACTIVE,
    /** Present but resting. */
    IDLE,
    /** Needs attention: missing a part, low. */
    WARNING,
    /** Broken or refused. */
    BROKEN
  }

  /**
   * How one slot is drawn. {@code ghost} names the outline shown in an empty socket ({@code core}, {@code rune},
   * {@code filter}, {@code head}, {@code chest}, {@code legs}, {@code feet}, {@code hand}, {@code item}); empty for none.
   */
  public record Cell(Role role, Tone tone, String ghost) {
    public Cell {
      Objects.requireNonNull(role, "role");
      Objects.requireNonNull(tone, "tone");
      ghost = ghost == null ? "" : ghost;
    }

    public static Cell of(Role role) {
      return new Cell(role, Tone.PLAIN, "");
    }

    /** What a button implies: decoration is {@code NONE}, a clickable button a {@code BUTTON}, anything else {@code SHOW}. */
    public static Cell of(MenuButton button) {
      if (button.meta().role() == MenuRole.DECORATION) {
        return of(Role.NONE);
      }
      return of(button.clickable() ? Role.BUTTON : Role.SHOW);
    }

    public Cell withTone(Tone newTone) {
      return new Cell(role, newTone, ghost);
    }
  }

  /** A framed group of cells with an optional heading drawn on its top edge; empty heading for none. */
  public record Panel(int column, int row, int width, int height, String heading, Tone tone) {
    public Panel {
      checkArea(column, row, width, height);
      heading = heading == null ? "" : heading;
      Objects.requireNonNull(tone, "tone");
    }
  }

  /**
   * One line of text across {@code width} cells of a row, vertically centred in it. Plain text; the tone picks its ink.
   */
  public record Label(int column, int row, int width, String text, Tone tone, Align align) {
    public Label {
      checkArea(column, row, width, 1);
      Objects.requireNonNull(text, "text");
      Objects.requireNonNull(tone, "tone");
      Objects.requireNonNull(align, "align");
    }
  }

  /** A text entry across {@code width} cells of a row, starting at the button that takes the text. */
  public record Field(int column, int row, int width) {
    public Field {
      checkArea(column, row, width, 1);
    }

    /** The slot of the button that takes the text. */
    public int slot() {
      return ChestMenu.slot(row, column);
    }
  }

  public enum Align {
    LEFT,
    CENTER,
    RIGHT
  }

  private static void checkArea(int column, int row, int width, int height) {
    if (column < 0 || row < 0 || width < 1 || height < 1 || column + width > ChestMenu.COLUMNS
        || row + height > ChestMenu.MAX_ROWS) {
      throw new IllegalArgumentException("area outside the chest: " + column + "," + row + " " + width + "x" + height);
    }
  }

  /** Collects a {@link MenuSkin}. Not thread-safe. */
  public static final class Builder {
    private final String id;
    private final String kit;
    private final List<Panel> panels = new ArrayList<>();
    private final List<Label> labels = new ArrayList<>();
    private final TreeMap<Integer, Cell> cells = new TreeMap<>();
    private final List<Field> fields = new ArrayList<>();
    private String note = "";
    private final TreeMap<String, String> data = new TreeMap<>();

    private Builder(String id, String kit) {
      this.id = checkId(id, "id");
      this.kit = checkId(kit, "kit");
    }

    public Builder panel(int column, int row, int width, int height, String heading) {
      return panel(new Panel(column, row, width, height, heading, Tone.PLAIN));
    }

    public Builder panel(Panel panel) {
      panels.add(Objects.requireNonNull(panel, "panel"));
      return this;
    }

    public Builder label(int column, int row, int width, String text, Tone tone, Align align) {
      labels.add(new Label(column, row, width, text, tone, align));
      return this;
    }

    public Builder cell(int slot, Cell cell) {
      if (slot < 0 || slot >= ChestMenu.MAX_ROWS * ChestMenu.COLUMNS) {
        throw new IllegalArgumentException("slot outside the chest: " + slot);
      }
      cells.put(slot, Objects.requireNonNull(cell, "cell"));
      return this;
    }

    public Builder cell(int column, int row, Cell cell) {
      return cell(ChestMenu.slot(row, column), cell);
    }

    public Builder field(int column, int row, int width) {
      fields.add(new Field(column, row, width));
      return this;
    }

    public Builder note(String text) {
      note = Objects.requireNonNull(text, "text");
      return this;
    }

    /**
     * Sets {@link #data()} entry {@code key} (1 to {@value #MAX_ID} characters) to {@code value} (at most
     * {@value #MAX_DATA_VALUE} characters), replacing an earlier value.
     */
    public Builder data(String key, String value) {
      checkId(key, "key");
      Objects.requireNonNull(value, "value");
      if (value.length() > MAX_DATA_VALUE) {
        throw new IllegalArgumentException("value must be at most " + MAX_DATA_VALUE + " characters: " + key);
      }
      if (!data.containsKey(key) && data.size() >= MAX_DATA) {
        throw new IllegalArgumentException("more than " + MAX_DATA + " data entries");
      }
      data.put(key, value);
      return this;
    }

    public MenuSkin build() {
      return new MenuSkin(this);
    }

    private static String checkId(String value, String name) {
      Objects.requireNonNull(value, name);
      if (value.isEmpty() || value.length() > MAX_ID) {
        throw new IllegalArgumentException(name + " must be 1.." + MAX_ID + " characters: " + value);
      }
      return value;
    }
  }
}
