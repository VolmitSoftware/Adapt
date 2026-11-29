package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.protocol.PanelTile;
import art.arcane.adapt.client.ui.UiDraw;
import art.arcane.adapt.client.ui.UiHost;
import art.arcane.adapt.client.ui.UiMouseEvent;
import art.arcane.adapt.client.ui.kit.Button;
import art.arcane.adapt.client.ui.kit.LegacyText;
import art.arcane.adapt.client.ui.kit.ProgressBar;
import art.arcane.adapt.client.ui.kit.Tooltip;
import art.arcane.adapt.client.ui.kit.UiControl;
import art.arcane.adapt.client.ui.kit.UiIcons;
import art.arcane.adapt.client.ui.kit.UiRect;
import art.arcane.adapt.client.ui.kit.UiTheme;
import art.arcane.adapt.client.ui.kit.UiTome;
import art.arcane.adapt.client.view.IconRef;
import art.arcane.adapt.platform.menu.ClickKind;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * One entry of a dressed panel, bare on the page and framed under the pointer or focus like the skill pages' tiles:
 * the icon, then the name on as many lines as it needs and never cut, the value as the muted line under it and, where
 * the dress gives one, a bar in the page's ink. Mouse buttons on it send the chest's clicks for its slot; the button at
 * its right lists the clicks the server named, which the tooltip also shows.
 */
final class PanelEntry extends RowTile {
    static final int PAD = 3;
    static final int ICON_GAP = 4;
    static final int BAR_GAP = 2;
    static final int BAR_HEIGHT = 4;
    static final int MORE = 14;
    /** The most lines a name or value wraps to before the last one gives way, which no real name reaches. */
    private static final int MOST_LINES = 8;

    private final int slot;
    private final PanelPageInputs inputs;
    private PanelTile data;
    private Double progress;
    private Button more;
    private int fitWidth = -1;
    private List<String> nameFit = List.of();
    private List<String> valueFit = List.of();

    PanelEntry(int slot, PanelPageInputs inputs) {
        super("entry:" + slot, () -> {
        });
        this.slot = slot;
        this.inputs = Objects.requireNonNull(inputs, "inputs");
    }

    int slot() {
        return slot;
    }

    PanelTile data() {
        return data;
    }

    void update(PanelTile tile, Double bar, UiHost host) {
        if (data == null || !data.name().equals(tile.name()) || !data.value().equals(tile.value())) {
            fitWidth = -1;
        }
        data = tile;
        progress = bar;
        setTooltip(inputs.actionTooltip(tile, host));
        if (inputs.namedAlternates(tile)) {
            if (more == null) {
                more = add(new Button("more:" + slot, UiTome.Glyph.MORE, () -> inputs.openActions(slot, more.bounds(), data)));
            }
            more.setTooltip(Tooltip.of(LegacyText.strip(tile.name())));
        } else if (more != null) {
            remove(more);
            more = null;
        }
    }

    Button moreButton() {
        return more;
    }

    @Override
    public String kind() {
        return "entry";
    }

    @Override
    public String label() {
        return LegacyText.strip(data.name());
    }

    @Override
    public void describe(Map<String, String> state) {
        state.put("slot", Integer.toString(slot));
        if (!data.value().isEmpty()) {
            state.put("value", LegacyText.strip(data.value()));
        }
        if (progress != null) {
            state.put("progress", Double.toString(progress));
        }
        if (data.glint()) {
            state.put("glint", "true");
        }
    }

    @Override
    IconRef icon() {
        return data.icon();
    }

    @Override
    boolean glint() {
        return data.glint();
    }

    @Override
    boolean locked() {
        return false;
    }

    @Override
    int nameColor(UiTheme theme) {
        return theme.text();
    }

    @Override
    String number() {
        return "";
    }

    @Override
    int numberColor(UiTheme theme) {
        return theme.text();
    }

    @Override
    String second() {
        return LegacyText.strip(data.value());
    }

    @Override
    int secondColor(UiTheme theme) {
        return theme.textMuted();
    }

    /** The name's lines in a row {@code width} wide. */
    List<String> nameLines(int width, UiDraw metrics) {
        fit(width, metrics);
        return nameFit;
    }

    /** The value's lines in a row {@code width} wide, none without a value. */
    List<String> valueLines(int width, UiDraw metrics) {
        fit(width, metrics);
        return valueFit;
    }

    /** The room the name and value have in a row {@code width} wide: right of the icon, left of the actions button. */
    int textRoom(int width) {
        return Math.max(1, width - PAD * 2 - UiIcons.SIZE - ICON_GAP - (more == null ? 0 : MORE + PAD));
    }

    private void fit(int width, UiDraw metrics) {
        if (width == fitWidth) {
            return;
        }
        fitWidth = width;
        int room = textRoom(width);
        nameFit = lines(metrics, data.name(), room);
        valueFit = data.value().isBlank() ? List.of() : lines(metrics, data.value(), room);
    }

    /**
     * {@code text} on the fewest lines it fits without a cut, by the cards' name rules, its leading colour carried to
     * every line; only text that no {@link #MOST_LINES} lines hold gives way at the end.
     */
    static List<String> lines(UiDraw metrics, String text, int room) {
        String colour = leadingColour(text);
        String bare = LegacyText.strip(text).strip();
        if (bare.isEmpty()) {
            return List.of();
        }
        List<String> fit = null;
        for (int count = 1; fit == null && count <= MOST_LINES; count++) {
            fit = CardName.fit(metrics, bare, room, count);
        }
        if (fit == null) {
            fit = NameLines.fit(metrics, bare, room + 1, MOST_LINES);
        }
        if (colour.isEmpty()) {
            return fit;
        }
        return fit.stream().map((String line) -> colour + line).toList();
    }

    /** The colour codes {@code text} opens with, formatting codes such as bold left out so widths stay as measured. */
    static String leadingColour(String text) {
        String colour = "";
        int index = 0;
        while (index + 1 < text.length() && text.charAt(index) == LegacyText.SECTION) {
            char code = Character.toLowerCase(text.charAt(index + 1));
            if (Character.digit(code, 16) >= 0 || code == 'r') {
                colour = code == 'r' ? "" : String.valueOf(LegacyText.SECTION) + code;
            }
            index += 2;
        }
        return colour;
    }

    @Override
    public int preferredHeight(int width, UiDraw metrics) {
        int lines = Math.max(1, nameLines(width, metrics).size()) + valueLines(width, metrics).size();
        int text = CardName.blockHeight(lines) + (progress == null ? 0 : BAR_GAP + BAR_HEIGHT);
        return Math.max(UiIcons.SIZE, text) + PAD * 2;
    }

    @Override
    protected void layout(UiDraw metrics) {
        if (more != null) {
            UiRect box = bounds();
            more.place(new UiRect(box.right() - PAD - MORE, box.centerY() - MORE / 2, MORE, MORE), metrics);
        }
    }

    @Override
    UiRect iconBounds() {
        UiRect box = bounds();
        return new UiRect(box.x() + PAD, box.y() + PAD, UiIcons.SIZE, UiIcons.SIZE);
    }

    @Override
    void paintCell(UiDraw draw, UiTheme theme, int backdrop) {
        UiRect box = bounds();
        UiRect icon = iconBounds();
        UiIcons.paintOn(draw, data.icon(), icon.x(), icon.y(), UiIcons.SIZE, data.glint(), backdrop);
        int left = icon.right() + ICON_GAP;
        List<String> name = nameLines(box.width(), draw);
        List<String> value = valueLines(box.width(), draw);
        int lines = Math.max(1, name.size()) + value.size();
        int height = CardName.blockHeight(lines) + (progress == null ? 0 : BAR_GAP + BAR_HEIGHT);
        int top = box.y() + PAD + Math.max(0, (UiIcons.SIZE - height) / 2);
        CardName.paint(draw, name, left, top, theme.text());
        int valueTop = top + Math.max(1, name.size()) * CardName.PITCH;
        CardName.paint(draw, value, left, valueTop, theme.textMuted());
        if (progress != null) {
            int barTop = top + CardName.blockHeight(lines) + BAR_GAP;
            ProgressBar.framed(draw, theme, left, barTop, left + textRoom(box.width()), BAR_HEIGHT, progress.floatValue(), theme.accent());
        }
        if (data.amount() > 1) {
            String count = Integer.toString(data.amount());
            int right = icon.right() + 1;
            int countTop = icon.bottom() - UiControl.CAP_HEIGHT;
            UiTome.soft(draw, right - draw.textWidth(count) - 1, countTop - 1, right, countTop + UiControl.CAP_HEIGHT + 1, backdrop);
            draw.text(count, right - draw.textWidth(count), countTop, theme.text(), false);
        }
    }

    @Override
    public boolean mousePressed(UiMouseEvent event) {
        ClickKind kind = inputs.press(slot, event);
        if (kind != null) {
            services().playClick();
            inputs.click(slot, kind);
        }
        return true;
    }

    @Override
    public boolean mouseReleased(UiMouseEvent event) {
        ClickKind kind = inputs.release(slot, event);
        if (kind != null) {
            inputs.click(slot, kind);
        }
        return true;
    }

    @Override
    public boolean activate() {
        services().playClick();
        inputs.click(slot, ClickKind.LEFT);
        return true;
    }
}
