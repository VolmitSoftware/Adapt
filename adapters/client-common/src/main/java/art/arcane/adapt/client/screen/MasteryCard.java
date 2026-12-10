package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.ui.UiDraw;
import art.arcane.adapt.client.ui.UiMouseButton;
import art.arcane.adapt.client.ui.UiMouseEvent;
import art.arcane.adapt.client.ui.kit.Button;
import art.arcane.adapt.client.ui.kit.Label;
import art.arcane.adapt.client.ui.kit.LegacyText;
import art.arcane.adapt.client.ui.kit.Tooltip;
import art.arcane.adapt.client.ui.kit.UiControl;
import art.arcane.adapt.client.ui.kit.UiEase;
import art.arcane.adapt.client.ui.kit.UiFrame;
import art.arcane.adapt.client.ui.kit.UiGroup;
import art.arcane.adapt.client.ui.kit.UiIcons;
import art.arcane.adapt.client.ui.kit.UiNode;
import art.arcane.adapt.client.ui.kit.UiRamp;
import art.arcane.adapt.client.ui.kit.UiRect;
import art.arcane.adapt.client.ui.kit.UiTheme;
import art.arcane.adapt.client.ui.kit.UiTome;
import art.arcane.adapt.client.view.MasterworkPage;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A Mastery or the capstone on the masterwork page as one card: its medallion with its name on the line beside it and
 * where it stands on the line under, one action at the right (Buy while it is for sale, or the button that opens a
 * bought Mastery's own menu), what it does under them, then the adaptations a Mastery binds as compact rows, as many
 * across as fit, each opening its adaptation. Only the action acts. An owned card has a gold edge.
 */
final class MasteryCard extends UiGroup {
    private static final int GAP = 4;
    private static final int LINE_GAP = 2;
    /** Distance from one row of members to the next. */
    private static final int MEMBER_PITCH = UiIcons.SIZE + 1;

    private final MasterworkPage.Entry entry;
    private final SpreadToken token;
    private final Label name;
    private final Label state;
    private final Button action;
    private final Label effect;
    private final List<Member> members = new ArrayList<>();

    /** The card of {@code entry}; {@code run} is what the button labelled {@code label} does, both null for no button. */
    MasteryCard(String id, MasterworkPage.Entry entry, String label, Runnable run) {
        super(id);
        this.entry = entry;
        token = add(new SpreadToken(id + ":token").show(entry.token(), switch (entry.tone()) {
            case GAIN -> SpreadToken.Look.GAIN;
            case OFFER -> SpreadToken.Look.MUTATED;
            case STILL -> SpreadToken.Look.TOOL;
            case CLOSED -> SpreadToken.Look.LOST;
        }));
        name = add(new Label(id + ":name", entry.name()).setColor(switch (entry.tone()) {
            case GAIN, OFFER -> 0;
            case STILL -> Palette.muted();
            case CLOSED -> Palette.bad();
        }));
        state = add(new Label(id + ":state", entry.value()).setColor(switch (entry.tone()) {
            case GAIN -> MasterworkMark.gold();
            case OFFER -> 0;
            case STILL, CLOSED -> Palette.muted();
        }));
        action = run == null ? null : add(new Button(id + ":action", label, Button.Style.PRIMARY, run));
        effect = add(new Label(id + ":effect", String.join("\n§r", entry.lines())).setWrap(true).setColor(Palette.muted()));
        effect.setVisible(!entry.lines().isEmpty());
    }

    /** Adds the adaptation {@code member} the Mastery binds as a row {@code id}; {@code open} opens it, or null. */
    void member(String id, MasterworkPage.Entry member, Runnable open) {
        members.add(add(new Member(id, member, open)));
    }

    @Override
    public String kind() {
        return "masterwork-card";
    }

    @Override
    public String label() {
        return entry.value().isEmpty() ? entry.name() : entry.name() + " " + entry.value();
    }

    @Override
    public void describe(Map<String, String> values) {
        values.put("tone", entry.tone().name());
        values.put("value", entry.value());
        values.put("members", Integer.toString(members.size()));
    }

    /** The width right of the medallion inside a card {@code width} wide. */
    private static int inner(int width) {
        return Math.max(1, width - 2 * Card.PAD - UiTome.TOKEN - GAP);
    }

    /** The width of one member's column: the widest member, at most {@code inner}. */
    private int column(int inner, UiDraw metrics) {
        int widest = 1;
        for (Member member : members) {
            widest = Math.max(widest, member.preferredWidth(metrics));
        }
        return Math.min(inner, widest);
    }

    private int across(int inner, int column) {
        return Math.max(1, (inner + GAP) / (column + GAP));
    }

    @Override
    public int preferredHeight(int width, UiDraw metrics) {
        int inner = inner(width);
        int height = Card.PAD + UiTome.TOKEN;
        if (effect.visible()) {
            height += LINE_GAP + effect.preferredHeight(inner, metrics);
        }
        if (!members.isEmpty()) {
            int across = across(inner, column(inner, metrics));
            height += LINE_GAP + ((members.size() + across - 1) / across) * MEMBER_PITCH - 1;
        }
        return height + Card.PAD;
    }

    @Override
    protected void layout(UiDraw metrics) {
        UiRect box = bounds();
        int top = box.y() + Card.PAD;
        int x = box.x() + Card.PAD + UiTome.TOKEN + GAP;
        int inner = inner(box.width());
        token.place(new UiRect(box.x() + Card.PAD, top, UiTome.TOKEN, UiTome.TOKEN), metrics);
        int side = inner;
        if (action != null) {
            int width = Math.min(inner, action.preferredWidth(metrics));
            int height = services().theme().controlHeight();
            action.place(new UiRect(x + inner - width, top + (UiTome.TOKEN - height) / 2, width, height), metrics);
            side = Math.max(1, inner - width - GAP);
        }
        int line = metrics.lineHeight();
        name.place(new UiRect(x, top, side, line), metrics);
        state.place(new UiRect(x, top + UiTome.TOKEN - line, side, line), metrics);
        int y = top + UiTome.TOKEN;
        if (effect.visible()) {
            int height = effect.preferredHeight(inner, metrics);
            effect.place(new UiRect(x, y + LINE_GAP, inner, height), metrics);
            y += LINE_GAP + height;
        } else {
            effect.place(UiRect.EMPTY, metrics);
        }
        int column = column(inner, metrics);
        int across = across(inner, column);
        for (int index = 0; index < members.size(); index++) {
            members.get(index).place(new UiRect(x + (index % across) * (column + GAP), y + LINE_GAP + (index / across) * MEMBER_PITCH,
                    column, UiIcons.SIZE), metrics);
        }
    }

    @Override
    protected void paint(UiFrame frame) {
        UiDraw draw = frame.draw();
        UiTheme theme = frame.theme();
        UiRect box = bounds();
        UiTome.soft(draw, box.x(), box.y(), box.right(), box.bottom(), UiEase.mix(theme.backdrop(), theme.text(), AdaptationTile.PLATE));
        if (entry.tone() == MasterworkPage.Tone.GAIN) {
            UiTome.softEdge(draw, box.x(), box.y(), box.width(), box.height(), UiRamp.gold(2));
        }
    }

    /** One adaptation a Mastery binds: its icon and name on one row, washed out while unlearned. */
    static final class Member extends UiNode {
        private final MasterworkPage.Entry entry;
        private final Runnable open;

        private Member(String id, MasterworkPage.Entry entry, Runnable open) {
            super(id);
            this.entry = entry;
            this.open = open;
        }

        @Override
        public String kind() {
            return "masterwork-member";
        }

        @Override
        public String label() {
            return entry.name();
        }

        @Override
        public void describe(Map<String, String> values) {
            values.put("tone", entry.tone().name());
        }

        @Override
        public boolean focusable() {
            return open != null;
        }

        @Override
        public boolean hittable() {
            return open != null;
        }

        @Override
        public boolean activate() {
            if (open == null) {
                return false;
            }
            open.run();
            return true;
        }

        @Override
        public boolean mousePressed(UiMouseEvent event) {
            return event.button() == UiMouseButton.LEFT && activate();
        }

        @Override
        public int preferredWidth(UiDraw metrics) {
            return UiIcons.SIZE + Card.PAD + metrics.textWidth(entry.name());
        }

        @Override
        public int preferredHeight(int width, UiDraw metrics) {
            return UiIcons.SIZE;
        }

        @Override
        protected void layout(UiDraw metrics) {
            setTooltip(preferredWidth(metrics) > bounds().width() ? Tooltip.of(entry.name()) : null);
        }

        @Override
        protected void paint(UiFrame frame) {
            UiDraw draw = frame.draw();
            UiTheme theme = frame.theme();
            UiRect box = bounds();
            boolean learned = entry.tone() == MasterworkPage.Tone.GAIN;
            UiIcons.paint(draw, entry.icon(), box.x(), box.y(), UiIcons.SIZE, false);
            if (!learned) {
                draw.fill(box.x(), box.y(), box.x() + UiIcons.SIZE, box.y() + UiIcons.SIZE, UiEase.fade(theme.backdrop(), AdaptationTile.UNLEARNED_WASH));
            }
            int x = box.x() + UiIcons.SIZE + Card.PAD;
            draw.text(LegacyText.truncate(draw, entry.name(), Math.max(1, box.right() - x)), x, UiControl.textY(box),
                    learned ? theme.text() : Palette.muted(), false);
            if (frame.isHovered(this) && open != null) {
                UiTome.softEdge(draw, box.x() - 1, box.y() - 1, box.width() + 2, box.height() + 2, theme.surfaceBorder());
            }
            if (frame.showsFocus(this)) {
                UiControl.focusRing(draw, box, theme);
            }
        }
    }
}
