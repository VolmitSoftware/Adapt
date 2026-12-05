package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.ui.UiDraw;
import art.arcane.adapt.client.ui.kit.ScrollArea;
import art.arcane.adapt.client.ui.kit.Button;
import art.arcane.adapt.client.ui.kit.Hallmark;
import art.arcane.adapt.client.ui.kit.Label;
import art.arcane.adapt.client.ui.kit.LegacyText;
import art.arcane.adapt.client.ui.kit.UiControl;
import art.arcane.adapt.client.ui.kit.UiFrame;
import art.arcane.adapt.client.ui.kit.UiGroup;
import art.arcane.adapt.client.ui.kit.UiNode;
import art.arcane.adapt.client.ui.kit.UiRect;
import art.arcane.adapt.client.view.MasterworkGains;
import art.arcane.adapt.client.view.MasterworkState;
import java.util.List;

import java.util.Map;
import java.util.Objects;

/**
 * A skill page's Masterwork control, by the skill's {@link MasterworkState}: an offered skill's button arms on the first
 * press, showing what the masterwork gives this player (the perk, the extra adaptation levels or the groups, each learned
 * adaptation's level before and after, each learned adaptation's own gain, that it closes mutation and is permanent),
 * and confirms on the second. The level and gain lines scroll in a box of their own between the lines above and the two
 * warnings, so a skill with many learned adaptations never pushes the warnings or the button off the page: the control
 * takes the height the page has, down to {@link #least}. A skill below the level or
 * mutated shows the button disabled with the reason beside it; a masterworked skill shows the emblem and "Masterworked"
 * over its perk; a hidden one shows nothing.
 */
final class MasterworkControl extends UiGroup {
    static final String STATUS = "masterwork:status";
    static final String PERK = "masterwork:perk";
    static final String BONUS = "masterwork:bonus";
    static final String LEVELS = "masterwork:levels";
    static final String GAINS = "masterwork:gains";
    static final String CLOSES = "masterwork:closes";
    static final String PERMANENT = "masterwork:permanent";
    static final String SCROLL = "masterwork:scroll";
    /** The lines of levels and gains the control keeps in view on a page short of room. */
    static final int LEAST_LINES = 3;
    private static final String ARROW = " \u00bb ";
    private static final int GAP = 4;
    private static final int LINE_GAP = 2;

    private final Button button;
    private final Label status;
    private final Label perk;
    private final Label bonus;
    private final Label levels;
    private final Label gained;
    private final Lists lists;
    private final ScrollArea scroll;
    private final Label closes;
    private final Label permanent;
    private final Runnable confirm;
    private MasterworkState state = MasterworkState.HIDDEN;
    private int requiredLevel;
    private int bonusLevels;
    private String groups = "";
    private String perkText = "";
    private MasterworkGains gains = MasterworkGains.NONE;
    private boolean busy;
    private boolean armed;

    MasterworkControl(String buttonId, Runnable confirm) {
        super("masterwork");
        this.confirm = Objects.requireNonNull(confirm, "confirm");
        button = add(new Button(buttonId, ScreenText.MASTERWORK.text(), Button.Style.PRIMARY, this::press));
        status = add(new Label(STATUS, ""));
        perk = add(new Label(PERK, "").setWrap(true));
        bonus = add(new Label(BONUS, ""));
        levels = new Label(LEVELS, "").setWrap(true);
        gained = new Label(GAINS, "").setWrap(true);
        lists = new Lists(levels, gained);
        scroll = add(new ScrollArea(SCROLL, lists));
        closes = add(new Label(CLOSES, ScreenText.MASTERWORK_NO_MUTATION.text()));
        permanent = add(new Label(PERMANENT, ScreenText.PERMANENT.text()));
        apply();
    }

    /**
     * Shows {@code next}; {@code busy} while another request waits for the server. {@code groupNames} names the skill's
     * masterwork groups, which replace the bonus levels when not empty; {@code offered} is what the masterwork gives
     * this player. Disarms once the skill is no longer offered.
     */
    void update(MasterworkState next, int required, int bonusCount, String groupNames, String perkLine, MasterworkGains offered,
                boolean waiting) {
        state = Objects.requireNonNull(next, "state");
        requiredLevel = required;
        bonusLevels = bonusCount;
        groups = groupNames == null ? "" : groupNames;
        perkText = perkLine == null ? "" : perkLine;
        gains = Objects.requireNonNull(offered, "offered");
        busy = waiting;
        if (state != MasterworkState.AVAILABLE) {
            armed = false;
        }
        apply();
    }

    boolean armed() {
        return armed;
    }

    void disarm() {
        if (armed) {
            armed = false;
            apply();
        }
    }

    private void press() {
        if (state != MasterworkState.AVAILABLE) {
            return;
        }
        if (!armed) {
            armed = true;
            apply();
            return;
        }
        armed = false;
        apply();
        confirm.run();
    }

    private void apply() {
        boolean done = state == MasterworkState.MASTERWORKED;
        boolean refused = state == MasterworkState.LEVEL_TOO_LOW || state == MasterworkState.MUTATED;
        setVisible(state.shown());
        button.setVisible(state.shown() && !done);
        button.setText(armed ? ScreenText.MASTERWORK_CONFIRM.text() : ScreenText.MASTERWORK.text());
        button.setEnabled(state == MasterworkState.AVAILABLE && !busy);
        String reason = switch (state) {
            case LEVEL_TOO_LOW -> ScreenText.LEVEL.text(requiredLevel);
            case MUTATED -> ScreenText.MASTERWORK_MUTATED.text();
            case MASTERWORKED -> ScreenText.MASTERWORKED.text();
            case HIDDEN, AVAILABLE -> "";
        };
        status.setText(reason);
        status.setVisible(refused || done);
        status.setColor(done ? MasterworkMark.gold() : Palette.muted());
        boolean told = armed || done;
        perk.setText(perkText);
        perk.setVisible(told && !LegacyText.isBlank(perkText));
        boolean grouped = !groups.isEmpty();
        bonus.setText(grouped ? ScreenText.MASTERWORK_GROUPED.text(groups) : ScreenText.MASTERWORK_BONUS.text(bonusLevels));
        bonus.setVisible(armed && (grouped || bonusLevels > 0));
        String levelLines = levelLines();
        levels.setText(levelLines);
        levels.setColor(Palette.muted());
        levels.setVisible(armed && !levelLines.isEmpty());
        String gainLines = gainLines();
        gained.setText(gainLines);
        gained.setColor(MasterworkMark.gold());
        gained.setVisible(armed && !gainLines.isEmpty());
        scroll.setVisible(levels.visible() || gained.visible());
        closes.setColor(Palette.bad());
        closes.setVisible(armed);
        permanent.setColor(Palette.bad());
        permanent.setVisible(armed);
        services().requestLayout();
    }

    /**
     * Each learned adaptation whose level rises, one to a line: its name and the level before and after. For a skill
     * with masterwork groups, each group and its members instead.
     */
    private String levelLines() {
        StringBuilder lines = new StringBuilder();
        for (MasterworkGains.Group group : gains.groups()) {
            if (!lines.isEmpty()) {
                lines.append('\n');
            }
            lines.append(group.name()).append(": ").append(group.listed());
        }
        for (MasterworkGains.Row row : gains.rows()) {
            if (!row.raised()) {
                continue;
            }
            if (!lines.isEmpty()) {
                lines.append('\n');
            }
            lines.append(row.name()).append(' ').append(ScreenText.roman(row.from())).append(ARROW).append(ScreenText.roman(row.to()));
            if (row.pastMax()) {
                lines.append(' ').append(ScreenText.MASTERWORK_PAST_MAX.text());
            }
        }
        return lines.toString();
    }

    /** Each learned adaptation's own gain, one to a line under its name. */
    private String gainLines() {
        StringBuilder lines = new StringBuilder();
        for (MasterworkGains.Row row : gains.rows()) {
            if (!row.learned() || row.text().isEmpty()) {
                continue;
            }
            if (!lines.isEmpty()) {
                lines.append('\n');
            }
            lines.append(row.name()).append(": ").append(row.text());
        }
        return lines.toString();
    }

    @Override
    public String kind() {
        return "masterwork";
    }

    @Override
    public void describe(Map<String, String> values) {
        values.put("state", state.name());
        values.put("armed", Boolean.toString(armed));
    }

    @Override
    public int preferredHeight(int width, UiDraw metrics) {
        return fixedHeight(width, metrics) + (scroll.visible() ? LINE_GAP + lists.preferredHeight(width, metrics) : 0);
    }

    /** The least height the control needs: everything but the lists whole, and {@link #LEAST_LINES} lines of them. */
    int least(int width, UiDraw metrics) {
        int height = fixedHeight(width, metrics);
        if (scroll.visible()) {
            height += LINE_GAP + Math.min(lists.preferredHeight(width, metrics), LEAST_LINES * metrics.lineHeight());
        }
        return height;
    }

    /** The button row and every shown line outside the scrolling lists. */
    private int fixedHeight(int width, UiDraw metrics) {
        int height = services().theme().controlHeight();
        for (Label line : List.of(perk, bonus, closes, permanent)) {
            if (line.visible()) {
                height += LINE_GAP + line.preferredHeight(width, metrics);
            }
        }
        return height;
    }

    @Override
    protected void layout(UiDraw metrics) {
        UiRect box = bounds();
        int row = services().theme().controlHeight();
        int x = box.x();
        if (button.visible()) {
            int width = Math.min(box.width(), button.preferredWidth(metrics));
            button.place(new UiRect(x, box.y(), width, row), metrics);
            x += width + GAP;
        } else {
            button.place(UiRect.EMPTY, metrics);
        }
        if (state == MasterworkState.MASTERWORKED) {
            x += Hallmark.SIZE + Hallmark.GAP;
        }
        place(status, new UiRect(x, box.y(), Math.max(0, box.right() - x), row), metrics);
        int y = box.y() + row;
        for (Label line : List.of(perk, bonus)) {
            y = line(line, box, y, metrics);
        }
        int below = 0;
        for (Label line : List.of(closes, permanent)) {
            if (line.visible()) {
                below += LINE_GAP + line.preferredHeight(box.width(), metrics);
            }
        }
        if (scroll.visible()) {
            y += LINE_GAP;
            int height = Math.max(0, Math.min(lists.preferredHeight(box.width(), metrics), box.bottom() - below - y));
            scroll.place(new UiRect(box.x(), y, box.width(), height), metrics);
            y += height;
        } else {
            scroll.place(UiRect.EMPTY, metrics);
        }
        for (Label line : List.of(closes, permanent)) {
            y = line(line, box, y, metrics);
        }
    }

    /** Places {@code line} under {@code y} at its own height when it shows; returns where the next line starts. */
    private static int line(Label line, UiRect box, int y, UiDraw metrics) {
        if (!line.visible()) {
            line.place(UiRect.EMPTY, metrics);
            return y;
        }
        int height = line.preferredHeight(box.width(), metrics);
        line.place(new UiRect(box.x(), y + LINE_GAP, box.width(), height), metrics);
        return y + LINE_GAP + height;
    }

    @Override
    protected void paintOver(UiFrame frame) {
        UiRect cell = status.bounds();
        if (state != MasterworkState.MASTERWORKED || cell.width() <= 0) {
            return;
        }
        UiDraw draw = frame.draw();
        int top = cell.height() <= draw.lineHeight() ? cell.y() + 1 : UiControl.textY(cell);
        Hallmark.draw(draw, cell.x() - Hallmark.GAP - Hallmark.SIZE, top, MasterworkMark.gold());
    }

    private static void place(UiNode node, UiRect cell, UiDraw metrics) {
        node.place(node.visible() ? cell : UiRect.EMPTY, metrics);
    }

    /** The level lines over the gain lines, each at its own height: what the control scrolls. */
    private static final class Lists extends UiGroup {
        private final Label levels;
        private final Label gained;

        private Lists(Label levels, Label gained) {
            super("masterwork:lists");
            this.levels = add(levels);
            this.gained = add(gained);
        }

        @Override
        public int preferredHeight(int width, UiDraw metrics) {
            int height = 0;
            for (Label line : List.of(levels, gained)) {
                if (line.visible()) {
                    height += (height > 0 ? LINE_GAP : 0) + line.preferredHeight(width, metrics);
                }
            }
            return height;
        }

        @Override
        protected void layout(UiDraw metrics) {
            UiRect box = bounds();
            int y = box.y();
            for (Label line : List.of(levels, gained)) {
                if (!line.visible()) {
                    line.place(UiRect.EMPTY, metrics);
                    continue;
                }
                int height = line.preferredHeight(box.width(), metrics);
                line.place(new UiRect(box.x(), y, box.width(), height), metrics);
                y += height + LINE_GAP;
            }
        }
    }
}
