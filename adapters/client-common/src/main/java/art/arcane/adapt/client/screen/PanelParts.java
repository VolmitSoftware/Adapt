package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.protocol.PanelTile;
import art.arcane.adapt.client.ui.UiDraw;
import art.arcane.adapt.client.ui.UiMouseEvent;
import art.arcane.adapt.client.ui.kit.LegacyText;
import art.arcane.adapt.client.ui.kit.UiControl;
import art.arcane.adapt.client.ui.kit.UiFade;
import art.arcane.adapt.client.ui.kit.UiFrame;
import art.arcane.adapt.client.ui.kit.UiIcons;
import art.arcane.adapt.client.ui.kit.UiNode;
import art.arcane.adapt.client.ui.kit.UiRect;
import art.arcane.adapt.client.ui.kit.UiTheme;
import art.arcane.adapt.client.view.IconRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** The pieces of a dressed panel that are not rows: the page's identity, its empty state and its header controls. */
final class PanelParts {
    private static final int GAP = 4;

    private PanelParts() {
    }

    /** The menu's subject as the page's identity: its icon, then its name in the page's ink and its value muted under it. */
    static final class Identity extends UiNode {
        private IconRef icon = IconRef.item("minecraft:air");
        private boolean glint;
        private String name = "";
        private String value = "";

        Identity() {
            super("identity");
        }

        void set(PanelTile tile) {
            icon = tile.icon();
            glint = tile.glint();
            name = tile.name();
            value = tile.value();
        }

        @Override
        public String kind() {
            return "summary";
        }

        @Override
        public String label() {
            return LegacyText.strip(name);
        }

        @Override
        public void describe(Map<String, String> state) {
            if (!value.isEmpty()) {
                state.put("value", LegacyText.strip(value));
            }
        }

        private int room(int width) {
            return Math.max(1, width - UiIcons.SIZE - GAP);
        }

        List<String> lines(int width, UiDraw metrics) {
            List<String> lines = new ArrayList<>(PanelEntry.lines(metrics, LegacyText.strip(name), room(width)));
            lines.addAll(PanelEntry.lines(metrics, value, room(width)));
            return lines;
        }

        @Override
        public int preferredHeight(int width, UiDraw metrics) {
            return Math.max(UiIcons.SIZE, CardName.blockHeight(Math.max(1, lines(width, metrics).size())));
        }

        @Override
        protected void paint(UiFrame frame) {
            UiDraw draw = frame.draw();
            UiTheme theme = frame.theme();
            UiRect box = bounds();
            UiIcons.paintOn(draw, icon, box.x(), box.y(), UiIcons.SIZE, glint, theme.backdrop());
            int left = box.x() + UiIcons.SIZE + GAP;
            List<String> named = PanelEntry.lines(draw, LegacyText.strip(name), room(box.width()));
            List<String> valued = PanelEntry.lines(draw, value, room(box.width()));
            int height = CardName.blockHeight(Math.max(1, named.size() + valued.size()));
            int top = box.y() + Math.max(0, (UiIcons.SIZE - height) / 2);
            CardName.paint(draw, named, left, top, theme.accent());
            CardName.paint(draw, valued, left, top + named.size() * CardName.PITCH, theme.textMuted());
        }
    }

    /** What a page with nothing to list shows: the INFO tile's icon, name and lines centred, or the plain words alone. */
    static final class Empty extends UiNode {
        private IconRef icon;
        private String name = "";
        private List<String> lore = List.of();

        Empty() {
            super("empty");
        }

        void set(PanelTile tile) {
            icon = tile.icon();
            name = tile.name();
            lore = tile.shownDescription();
        }

        void set(String words) {
            icon = null;
            name = words;
            lore = List.of();
        }

        @Override
        public String kind() {
            return "empty";
        }

        @Override
        public String label() {
            return LegacyText.strip(name);
        }

        private List<String> lines(int width, UiDraw metrics) {
            List<String> lines = new ArrayList<>(PanelEntry.lines(metrics, name, width));
            for (String line : lore) {
                if (!LegacyText.isBlank(line)) {
                    lines.addAll(PanelEntry.lines(metrics, line, width));
                }
            }
            return lines;
        }

        @Override
        public int preferredHeight(int width, UiDraw metrics) {
            return GAP * 2 + (icon == null ? 0 : UiIcons.SIZE + GAP) + CardName.blockHeight(Math.max(1, lines(width, metrics).size()));
        }

        @Override
        protected void paint(UiFrame frame) {
            UiDraw draw = frame.draw();
            UiTheme theme = frame.theme();
            UiRect box = bounds();
            int y = box.y() + GAP;
            if (icon != null) {
                UiIcons.paintOn(draw, icon, box.centerX() - UiIcons.SIZE / 2, y, UiIcons.SIZE, false, theme.backdrop());
                y += UiIcons.SIZE + GAP;
            }
            List<String> named = PanelEntry.lines(draw, name, box.width());
            for (String line : named) {
                draw.text(line, box.centerX() - draw.textWidth(line) / 2, y, theme.text(), false);
                y += CardName.PITCH;
            }
            for (String text : lore) {
                if (LegacyText.isBlank(text)) {
                    continue;
                }
                for (String line : PanelEntry.lines(draw, text, box.width())) {
                    draw.text(line, box.centerX() - draw.textWidth(line) / 2, y, theme.textMuted(), false);
                    y += CardName.PITCH;
                }
            }
        }
    }

    /** What a header control does with the pointer and keys: the page sends them as the chest's clicks. */
    interface MarkInput {
        void pressed(ActionMark mark, UiMouseEvent event);

        void released(ActionMark mark, UiMouseEvent event);

        void activated(ActionMark mark);
    }

    /** An ACTION tile as a quiet icon control in the page's header, its name, lore and clicks in its tooltip. */
    static final class ActionMark extends UiNode {
        private final int slot;
        private final MarkInput input;
        private final UiFade hover = new UiFade(UiControl.HOVER_MILLIS);
        private PanelTile data;

        ActionMark(int slot, MarkInput input) {
            super("action:" + slot);
            this.slot = slot;
            this.input = Objects.requireNonNull(input, "input");
        }

        int slot() {
            return slot;
        }

        PanelTile data() {
            return data;
        }

        void update(PanelTile tile) {
            data = tile;
        }

        @Override
        public String kind() {
            return "button";
        }

        @Override
        public String label() {
            return LegacyText.strip(data.name());
        }

        @Override
        public boolean focusable() {
            return true;
        }

        @Override
        public boolean hittable() {
            return true;
        }

        @Override
        public int preferredWidth(UiDraw metrics) {
            return AdaptScreen.BAR;
        }

        @Override
        public int preferredHeight(int width, UiDraw metrics) {
            return AdaptScreen.BAR;
        }

        @Override
        public boolean mousePressed(UiMouseEvent event) {
            input.pressed(this, event);
            return true;
        }

        @Override
        public boolean mouseReleased(UiMouseEvent event) {
            input.released(this, event);
            return true;
        }

        @Override
        public boolean activate() {
            input.activated(this);
            return true;
        }

        @Override
        protected void paint(UiFrame frame) {
            UiDraw draw = frame.draw();
            UiTheme theme = frame.theme();
            UiRect box = bounds();
            float lift = hover.update(frame.motion(), frame.isHovered(this) || frame.showsFocus(this));
            UiControl.State state = UiControl.State.of(true, frame.isPressed(this), lift);
            if (state == UiControl.State.HOVER || state == UiControl.State.PRESSED) {
                UiControl.face(draw, box, state, theme);
            }
            if (frame.showsFocus(this)) {
                UiControl.focusRing(draw, box, theme);
            }
            int sink = state == UiControl.State.PRESSED ? UiControl.SINK : 0;
            UiIcons.paintOn(draw, data.icon(), box.x() + (box.width() - UiIcons.SIZE) / 2, box.y() + (box.height() - UiIcons.SIZE) / 2 + sink,
                    UiIcons.SIZE, data.glint(), theme.backdrop());
        }
    }
}
