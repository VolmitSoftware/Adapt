package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.ui.UiDraw;
import art.arcane.adapt.client.ui.kit.Button;
import art.arcane.adapt.client.ui.kit.Label;
import art.arcane.adapt.client.ui.kit.UiGroup;
import art.arcane.adapt.client.ui.kit.UiRect;
import art.arcane.adapt.client.view.MasterworkState;
import art.arcane.adapt.client.ui.kit.LegacyText;

import java.util.Objects;

/**
 * A skill page's Masterwork control, by the skill's {@link MasterworkState}: the button that opens the skill's
 * {@link MasterworkScreen}, with what stands in the way beside it (the level it needs, or Mutated, which also disables
 * it), or Masterworked over the perk once done. A hidden state shows nothing.
 */
final class MasterworkControl extends UiGroup {
    static final String STATUS = "masterwork:status";
    static final String PERK = "masterwork:perk";
    private static final int GAP = 4;
    private static final int LINE_GAP = 2;

    private final Button button;
    private final Label status;
    private final Label perk;
    private MasterworkState state = MasterworkState.HIDDEN;

    MasterworkControl(String buttonId, Runnable open) {
        super("masterwork");
        button = add(new Button(buttonId, ScreenText.MASTERWORK.text(), Objects.requireNonNull(open, "open")));
        status = add(new Label(STATUS, ""));
        perk = add(new Label(PERK, "").setWrap(true));
        update(MasterworkState.HIDDEN, 0, "");
    }

    /** Shows {@code next}; {@code required} is the level masterworking needs and {@code perkLine} the skill's perk. */
    void update(MasterworkState next, int required, String perkLine) {
        state = Objects.requireNonNull(next, "state");
        boolean done = state == MasterworkState.MASTERWORKED;
        setVisible(state.shown());
        button.setStyle(state == MasterworkState.AVAILABLE ? Button.Style.PRIMARY : Button.Style.NORMAL);
        button.setEnabled(state != MasterworkState.MUTATED);
        status.setText(switch (state) {
            case LEVEL_TOO_LOW -> ScreenText.LEVEL.text(required);
            case MUTATED -> ScreenText.MASTERWORK_MUTATED.text();
            case MASTERWORKED -> ScreenText.MASTERWORKED.text();
            case HIDDEN, AVAILABLE -> "";
        });
        status.setVisible(state.shown() && state != MasterworkState.AVAILABLE);
        status.setColor(done ? MasterworkMark.gold() : Palette.muted());
        perk.setText(perkLine == null ? "" : perkLine);
        perk.setVisible(done && !LegacyText.isBlank(perk.text()));
        services().requestLayout();
    }

    MasterworkState state() {
        return state;
    }

    @Override
    public int preferredHeight(int width, UiDraw metrics) {
        if (!state.shown()) {
            return 0;
        }
        int height = services().theme().controlHeight();
        if (perk.visible()) {
            height += LINE_GAP + perk.preferredHeight(width, metrics);
        }
        return height;
    }

    @Override
    protected void layout(UiDraw metrics) {
        UiRect box = bounds();
        int row = services().theme().controlHeight();
        int buttonWidth = Math.min(box.width(), button.preferredWidth(metrics));
        button.place(new UiRect(box.x(), box.y(), buttonWidth, row), metrics);
        int statusX = box.x() + buttonWidth + GAP;
        status.place(status.visible() ? new UiRect(statusX, box.y(), Math.max(0, box.right() - statusX), row) : UiRect.EMPTY, metrics);
        int y = box.y() + row + LINE_GAP;
        perk.place(perk.visible() ? new UiRect(box.x(), y, box.width(), Math.max(0, box.bottom() - y)) : UiRect.EMPTY, metrics);
    }
}
