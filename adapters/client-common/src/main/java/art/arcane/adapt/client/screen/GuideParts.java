package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.ui.UiDraw;
import art.arcane.adapt.client.ui.kit.LegacyText;
import art.arcane.adapt.client.ui.kit.Tooltip;
import art.arcane.adapt.client.ui.kit.UiFrame;
import art.arcane.adapt.client.ui.kit.UiGroup;
import art.arcane.adapt.client.ui.kit.UiIcons;
import art.arcane.adapt.client.ui.kit.UiNode;
import art.arcane.adapt.client.ui.kit.UiRect;
import art.arcane.adapt.client.ui.kit.UiTheme;
import art.arcane.adapt.client.view.GuideView;
import art.arcane.adapt.client.view.IconRef;
import art.arcane.adapt.client.view.RecipeView;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The pieces of a guide in the book: a page's row on the index ({@link Tile}), the page's title ({@link Title}), a line
 * of text ({@link Line}), a step
 * done in the world ({@link Step}) and a labelled row of items ({@link Items}). Items sit in {@link RecipeDiagram}'s
 * sunken slots, each naming its item in its tooltip, and a step that makes something points at it with the diagram's
 * arrow. A locked page shows the same content veiled, as a recipe the shown level does not unlock is.
 */
final class GuideParts {
    /** Space between a step's text and its slots, and between lines of slots. */
    static final int LINE_GAP = 3;
    /** Space after a step's number and after a row's label. */
    static final int LEAD_GAP = 4;

    private GuideParts() {
    }

    /** A page on the guide's index: its icon and title, and for a locked page the unlock under a lock. */
    static final class Tile extends RowTile {
        private static final int ALONE_TOP = 8;

        private GuideView.Entry entry;
        private boolean locked;

        Tile(String id, Runnable open) {
            super(id, open);
        }

        void update(GuideView.Entry next, boolean nextLocked) {
            entry = next;
            locked = nextLocked;
            setTooltip(locked ? new Tooltip(entry.title(), List.of("§6" + entry.unlock())) : null);
        }

        @Override
        public String kind() {
            return "guide-page";
        }

        @Override
        public String label() {
            return entry == null ? "" : LegacyText.strip(entry.title());
        }

        @Override
        public void describe(Map<String, String> state) {
            state.put("page", entry == null ? "" : entry.id());
            state.put("locked", Boolean.toString(locked));
        }

        @Override
        IconRef icon() {
            return entry.icon().icon();
        }

        @Override
        int nameTop() {
            return second().isEmpty() ? ALONE_TOP : FIRST_LINE;
        }

        @Override
        int nameColor(UiTheme theme) {
            return locked ? theme.textMuted() : theme.text();
        }

        @Override
        String number() {
            return "";
        }

        @Override
        int numberColor(UiTheme theme) {
            return theme.textMuted();
        }

        @Override
        String second() {
            return locked ? LegacyText.strip(entry.unlock()) : "";
        }

        @Override
        int secondColor(UiTheme theme) {
            return Palette.lock();
        }

        @Override
        boolean locked() {
            return locked;
        }
    }

    /** The page's icon and title in the page's accent, muted while the page is locked. */
    static final class Title extends UiNode {
        private static final int GAP = 4;

        private GuideView.Entry entry;
        private boolean locked;

        Title() {
            super("guide:title");
        }

        void show(GuideView.Entry next, boolean nextLocked) {
            entry = next;
            locked = nextLocked;
        }

        @Override
        public String kind() {
            return "guide-title";
        }

        @Override
        public String label() {
            return entry == null ? "" : LegacyText.strip(entry.title());
        }

        @Override
        public void describe(Map<String, String> state) {
            state.put("locked", Boolean.toString(locked));
        }

        @Override
        public int preferredHeight(int width, UiDraw metrics) {
            return Math.max(UiIcons.SIZE, metrics.wrappedHeight(label(), Math.max(1, width - UiIcons.SIZE - GAP)));
        }

        @Override
        protected void paint(UiFrame frame) {
            if (entry == null) {
                return;
            }
            UiDraw draw = frame.draw();
            UiTheme theme = frame.theme();
            UiRect box = bounds();
            UiIcons.paintOn(draw, entry.icon().icon(), box.x(), box.y(), UiIcons.SIZE, false, theme.backdrop());
            int textX = box.x() + UiIcons.SIZE + GAP;
            int textWidth = Math.max(1, box.right() - textX);
            int textY = draw.wrappedHeight(label(), textWidth) > draw.lineHeight() ? box.y() : box.y() + (UiIcons.SIZE - draw.lineHeight()) / 2 + 1;
            draw.wrappedText(label(), textX, textY, textWidth, locked ? theme.textMuted() : theme.accent(), false);
        }
    }

    /** A line of text wrapped to the full width of the page, as step text is, muted while the page is locked. */
    static final class Line extends UiNode {
        private final String text;
        private boolean locked;

        Line(String id, String text) {
            super(id);
            this.text = Objects.requireNonNull(text, "text");
        }

        void setLocked(boolean faded) {
            locked = faded;
        }

        @Override
        public String kind() {
            return "guide-line";
        }

        @Override
        public String label() {
            return LegacyText.strip(text);
        }

        @Override
        public void describe(Map<String, String> state) {
            state.put("locked", Boolean.toString(locked));
        }

        @Override
        public int preferredHeight(int width, UiDraw metrics) {
            return metrics.wrappedHeight(text, Math.max(1, width));
        }

        @Override
        protected void paint(UiFrame frame) {
            UiRect box = bounds();
            UiTheme theme = frame.theme();
            frame.draw().wrappedText(text, box.x(), box.y(), Math.max(1, box.width()), locked ? theme.textMuted() : theme.text(), false);
        }
    }

    /**
     * One step: its number in the accent, the text wrapped beside it, and under the text its items in slots in order,
     * then the arrow and the result when it makes one. Slots run on to another line when the page is too narrow.
     */
    static final class Step extends UiGroup {
        private final GuideView.Step step;
        private final List<RecipeDiagram.Slot> items = new ArrayList<>();
        private final RecipeDiagram.Slot result;
        private boolean locked;

        Step(String id, GuideView.Step step) {
            super(id);
            this.step = Objects.requireNonNull(step, "step");
            for (int index = 0; index < step.items().size(); index++) {
                items.add(add(new RecipeDiagram.Slot(id + ":in:" + index, step.items().get(index), false, false)));
            }
            result = step.result().empty() ? null : add(new RecipeDiagram.Slot(id + ":out", step.result(), true, false));
        }

        void setLocked(boolean faded) {
            locked = faded;
            for (RecipeDiagram.Slot slot : items) {
                slot.setLocked(faded);
            }
            if (result != null) {
                result.setLocked(faded);
            }
        }

        @Override
        public String kind() {
            return "guide-step";
        }

        @Override
        public String label() {
            return LegacyText.strip(step.text());
        }

        @Override
        public void describe(Map<String, String> state) {
            state.put("number", Integer.toString(step.number()));
            state.put("items", Integer.toString(items.size()));
            state.put("result", result == null ? "" : result.item().icon().itemId());
            state.put("locked", Boolean.toString(locked));
        }

        private String numeral() {
            return step.number() + ".";
        }

        private int indent(UiDraw metrics) {
            return metrics.textWidth("9.") + LEAD_GAP;
        }

        private List<Integer> widths() {
            List<Integer> widths = new ArrayList<>();
            for (int index = 0; index < items.size(); index++) {
                widths.add(RecipeDiagram.SLOT);
            }
            if (result != null) {
                widths.add(RecipeDiagram.ARROW_ROOM - 2 * AdaptScreen.PAGE_GAP);
                widths.add(RecipeDiagram.SLOT);
            }
            return widths;
        }

        private int textHeight(int width, UiDraw metrics) {
            return metrics.wrappedHeight(step.text(), Math.max(1, width - indent(metrics)));
        }

        @Override
        public int preferredHeight(int width, UiDraw metrics) {
            int text = textHeight(width, metrics);
            List<int[]> spots = SlotLine.spots(widths(), width - indent(metrics));
            return spots.isEmpty() ? text : text + LINE_GAP + SlotLine.height(spots);
        }

        @Override
        protected void layout(UiDraw metrics) {
            UiRect box = bounds();
            int left = box.x() + indent(metrics);
            int top = box.y() + textHeight(box.width(), metrics) + LINE_GAP;
            List<int[]> spots = SlotLine.spots(widths(), box.width() - indent(metrics));
            for (int index = 0; index < items.size(); index++) {
                seat(items.get(index), left, top, spots.get(index), metrics);
            }
            if (result != null) {
                seat(result, left, top, spots.get(spots.size() - 1), metrics);
            }
        }

        @Override
        protected void paint(UiFrame frame) {
            UiDraw draw = frame.draw();
            UiTheme theme = frame.theme();
            UiRect box = bounds();
            int ink = locked ? theme.textMuted() : theme.text();
            draw.text(numeral(), box.x(), box.y(), locked ? theme.textMuted() : theme.accent(), false);
            int left = box.x() + indent(draw);
            draw.wrappedText(step.text(), left, box.y(), Math.max(1, box.right() - left), ink, false);
            if (result != null) {
                List<int[]> spots = SlotLine.spots(widths(), box.width() - indent(draw));
                int[] arrow = spots.get(spots.size() - 2);
                int top = box.y() + textHeight(box.width(), draw) + LINE_GAP;
                RecipeDiagram.arrow(draw, left + arrow[0] + AdaptScreen.PAGE_GAP, top + arrow[1] + (RecipeDiagram.SLOT - RecipeDiagram.ARROW_HEIGHT) / 2,
                        locked ? theme.textDisabled() : theme.textMuted());
            }
        }
    }

    /** A short label and the items it names in slots after it, the labels of a page's rows sharing one column. */
    static final class Items extends UiGroup {
        private final GuideView.Row row;
        private final List<RecipeDiagram.Slot> slots = new ArrayList<>();
        private int column;
        private boolean locked;

        Items(String id, GuideView.Row row) {
            super(id);
            this.row = Objects.requireNonNull(row, "row");
            for (int index = 0; index < row.items().size(); index++) {
                slots.add(add(new RecipeDiagram.Slot(id + ":item:" + index, row.items().get(index), false, false)));
            }
        }

        /** The width of the label column this row shares with the other rows of its page. */
        void setColumn(int width) {
            column = width;
        }

        int labelWidth(UiDraw metrics) {
            return metrics.textWidth(LegacyText.strip(row.label()));
        }

        void setLocked(boolean faded) {
            locked = faded;
            for (RecipeDiagram.Slot slot : slots) {
                slot.setLocked(faded);
            }
        }

        @Override
        public String kind() {
            return "guide-row";
        }

        @Override
        public String label() {
            return LegacyText.strip(row.label());
        }

        @Override
        public void describe(Map<String, String> state) {
            state.put("items", Integer.toString(slots.size()));
            state.put("locked", Boolean.toString(locked));
        }

        private int lead(int width) {
            return Math.min(column, width / 2) + LEAD_GAP;
        }

        private List<Integer> widths() {
            List<Integer> widths = new ArrayList<>();
            for (int index = 0; index < slots.size(); index++) {
                widths.add(RecipeDiagram.SLOT);
            }
            return widths;
        }

        @Override
        public int preferredHeight(int width, UiDraw metrics) {
            return Math.max(metrics.lineHeight(), SlotLine.height(SlotLine.spots(widths(), width - lead(width))));
        }

        @Override
        protected void layout(UiDraw metrics) {
            UiRect box = bounds();
            List<int[]> spots = SlotLine.spots(widths(), box.width() - lead(box.width()));
            for (int index = 0; index < slots.size(); index++) {
                seat(slots.get(index), box.x() + lead(box.width()), box.y(), spots.get(index), metrics);
            }
        }

        @Override
        protected void paint(UiFrame frame) {
            UiDraw draw = frame.draw();
            UiTheme theme = frame.theme();
            UiRect box = bounds();
            String text = LegacyText.truncate(draw, label(), lead(box.width()) - LEAD_GAP);
            draw.text(text, box.x(), box.y() + (RecipeDiagram.SLOT - draw.lineHeight()) / 2 + 1, locked ? theme.textMuted() : theme.text(), false);
        }
    }

    private static void seat(UiNode slot, int left, int top, int[] spot, UiDraw metrics) {
        slot.place(new UiRect(left + spot[0], top + spot[1], RecipeDiagram.SLOT, RecipeDiagram.SLOT), metrics);
    }

    /** Pieces of the given widths set left to right {@link RecipeDiagram#SLOT_GAP} apart, wrapping at the width given. */
    static final class SlotLine {
        private SlotLine() {
        }

        /** Where each piece goes, as {x, y} from the line's top left. */
        static List<int[]> spots(List<Integer> widths, int width) {
            List<int[]> spots = new ArrayList<>(widths.size());
            int x = 0;
            int y = 0;
            for (int piece : widths) {
                if (x > 0 && x + piece > width) {
                    x = 0;
                    y += RecipeDiagram.SLOT + LINE_GAP;
                }
                spots.add(new int[] {x, y});
                x += piece + RecipeDiagram.SLOT_GAP;
            }
            return spots;
        }

        static int height(List<int[]> spots) {
            return spots.isEmpty() ? 0 : spots.get(spots.size() - 1)[1] + RecipeDiagram.SLOT;
        }
    }
}
