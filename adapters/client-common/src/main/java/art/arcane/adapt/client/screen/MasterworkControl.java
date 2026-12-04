package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.ui.UiDraw;
import art.arcane.adapt.client.ui.kit.Button;
import art.arcane.adapt.client.ui.kit.Hallmark;
import art.arcane.adapt.client.ui.kit.Label;
import art.arcane.adapt.client.ui.kit.LegacyText;
import art.arcane.adapt.client.ui.kit.UiControl;
import art.arcane.adapt.client.ui.kit.UiFrame;
import art.arcane.adapt.client.ui.kit.UiGroup;
import art.arcane.adapt.client.ui.kit.UiNode;
import art.arcane.adapt.client.ui.kit.UiRect;
import art.arcane.adapt.client.view.MasterworkState;

import java.util.Map;
import java.util.Objects;

/**
 * A skill page's Masterwork control, by the skill's {@link MasterworkState}: an offered skill's button arms on the first
 * press, showing the perk and the extra adaptation levels, and confirms on the second; a skill below the level or
 * mutated shows the button disabled with the reason beside it; a masterworked skill shows the emblem and "Masterworked"
 * over its perk; a hidden one shows nothing.
 */
final class MasterworkControl extends UiGroup {
    static final String STATUS = "masterwork:status";
    static final String PERK = "masterwork:perk";
    static final String BONUS = "masterwork:bonus";
    private static final int GAP = 4;
    private static final int LINE_GAP = 2;

    private final Button button;
    private final Label status;
    private final Label perk;
    private final Label bonus;
    private final Runnable confirm;
    private MasterworkState state = MasterworkState.HIDDEN;
    private int requiredLevel;
    private int bonusLevels;
    private String groups = "";
    private String perkText = "";
    private boolean busy;
    private boolean armed;

    MasterworkControl(String buttonId, Runnable confirm) {
        super("masterwork");
        this.confirm = Objects.requireNonNull(confirm, "confirm");
        button = add(new Button(buttonId, ScreenText.MASTERWORK.text(), Button.Style.PRIMARY, this::press));
        status = add(new Label(STATUS, ""));
        perk = add(new Label(PERK, "").setWrap(true));
        bonus = add(new Label(BONUS, ""));
        apply();
    }

    /**
     * Shows {@code next}; {@code busy} while another request waits for the server. {@code groupNames} names the skill's
     * masterwork groups, which replace the bonus levels when not empty. Disarms once the skill is no longer offered.
     */
    void update(MasterworkState next, int required, int bonusCount, String groupNames, String perkLine, boolean waiting) {
        state = Objects.requireNonNull(next, "state");
        requiredLevel = required;
        bonusLevels = bonusCount;
        groups = groupNames == null ? "" : groupNames;
        perkText = perkLine == null ? "" : perkLine;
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
        services().requestLayout();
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
        int height = services().theme().controlHeight();
        if (perk.visible()) {
            height += LINE_GAP + perk.preferredHeight(width, metrics);
        }
        if (bonus.visible()) {
            height += LINE_GAP + bonus.preferredHeight(width, metrics);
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
        if (perk.visible()) {
            y += LINE_GAP;
            int height = perk.preferredHeight(box.width(), metrics);
            perk.place(new UiRect(box.x(), y, box.width(), height), metrics);
            y += height;
        } else {
            perk.place(UiRect.EMPTY, metrics);
        }
        if (bonus.visible()) {
            y += LINE_GAP;
            bonus.place(new UiRect(box.x(), y, box.width(), bonus.preferredHeight(box.width(), metrics)), metrics);
        } else {
            bonus.place(UiRect.EMPTY, metrics);
        }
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
}
