package art.arcane.adapt.client.skin;

import art.arcane.adapt.client.screen.ScreenText;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Where the golem screen puts everything, in container pixels. Left: a panel with the golem's name over it, its portrait
 * (the body part's slot sits under the picture, so its tooltip shows there), health and the mode control. Right: three
 * rows of headed sections (cores, home and channels; runes; toggles, carried, essence and the golem's own actions),
 * with the guide at the top right. Parts this layout does not know go to a row under both, then the player's inventory.
 * Pure geometry: text widths are estimated from the default font, and painting cuts text that runs long.
 */
final class GolemStageLayout {
    static final int WIDTH = 296;
    static final int CELL = SkinPlan.CELL;
    static final int TEXT_HEIGHT = SkinPlan.TEXT_HEIGHT;
    /** Left edge of the right column's first well. */
    static final int COLUMN_X = 102;
    /** Right edge no well may pass. */
    static final int RIGHT = WIDTH - 8;
    static final int SECTION_GAP = 8;
    /** Item tops of the right column's three rows; each heading sits 12 pixels above its row. */
    static final int[] ROW_Y = {18, 56, 94};
    static final int HEADING_LIFT = 12;
    static final Box PANEL = new Box(7, 15, 86, 98);
    static final Box PORTRAIT_WELL = new Box(23, 18, 54, 54);
    static final Box PORTRAIT = new Box(26, 21, 48, 48);
    static final Box NAME = new Box(8, 6, 85, TEXT_HEIGHT);
    static final Box HEALTH_TEXT = new Box(11, 75, 78, TEXT_HEIGHT);
    static final Box HEALTH_BAR = new Box(11, 85, 78, 5);
    static final StageLayout.Spot BODY = new StageLayout.Spot(42, 37);
    static final StageLayout.Spot MODE = new StageLayout.Spot(12, 93);
    static final Box MODE_NAME = new Box(32, 97, 57, TEXT_HEIGHT);
    static final StageLayout.Spot GUIDE = new StageLayout.Spot(RIGHT - CELL + 1, ROW_Y[0]);
    static final int OVERFLOW_X = 8;
    static final int OVERFLOW_HEADING_Y = 118;
    static final int OVERFLOW_Y = 130;
    static final int OVERFLOW_PER_ROW = (RIGHT - OVERFLOW_X) / CELL;
    /** Bottom of the left panel and of the right column's last row of panels. */
    static final int TOP_BOTTOM = PANEL.y() + PANEL.height();
    /** Pixels from the hotbar's item top to the window's bottom, as in a chest window. */
    static final int HOTBAR_TO_BOTTOM = 25;

    static final String BODY_PART = "golem-body";
    static final String MODE_PART = "golem-mode";
    static final String GUIDE_PART = "golem-guide";
    private static final String RUNE_PREFIX = "golem-rune-";
    private static final Map<String, Group> GROUPS = groups();

    enum Group {
        CORES(0, ScreenText.GOLEM_CORES),
        HOME(0, ScreenText.GOLEM_HOME),
        CHANNELS(0, ScreenText.GOLEM_CHANNELS),
        RUNES(1, ScreenText.GOLEM_RUNES),
        TOGGLES(2, ScreenText.GOLEM_TOGGLES),
        CARRIED(2, ScreenText.GOLEM_CARRIED),
        ESSENCE(2, ScreenText.GOLEM_ESSENCE),
        ACTIONS(2, ScreenText.GOLEM_ACTIONS),
        MORE(-1, ScreenText.GOLEM_MORE);

        private final int row;
        private final ScreenText heading;

        Group(int row, ScreenText heading) {
            this.row = row;
            this.heading = heading;
        }

        /** The heading in the client's language; a bone golem's carried tab opens its gear. */
        String heading(String body) {
            return this == CARRIED && "bone".equals(body) ? ScreenText.GOLEM_GEAR.text() : heading.text();
        }
    }

    record Box(int x, int y, int width, int height) {
        boolean overlaps(Box other) {
            return x < other.x + other.width && other.x < x + width && y < other.y + other.height && other.y < y + height;
        }

        boolean inside(int left, int top, int right, int bottom) {
            return x >= left && y >= top && x + width <= right && y + height <= bottom;
        }

        static Box well(StageLayout.Spot spot) {
            return new Box(spot.x() - 1, spot.y() - 1, CELL, CELL);
        }
    }

    /** A headed group of controls: its wells in a row inside {@code panel}, the heading over them. */
    record Section(Group group, String heading, Box headingBox, Box panel, List<Integer> slots) {
        Section {
            slots = List.copyOf(slots);
        }
    }

    private final StageLayout stage;
    private final List<Section> sections;
    private final int bodySlot;
    private final int modeSlot;
    private final Box status;

    private GolemStageLayout(StageLayout stage, List<Section> sections, int bodySlot, int modeSlot, Box status) {
        this.stage = stage;
        this.status = status;
        this.sections = List.copyOf(sections);
        this.bodySlot = bodySlot;
        this.modeSlot = modeSlot;
    }

    /**
     * Lays out {@code parts}, the part id in each container slot, for a golem of {@code body}. Slots outside the
     * container are left out.
     */
    static GolemStageLayout of(Map<Integer, String> parts, String body, int containerSlots) {
        Objects.requireNonNull(parts, "parts");
        Map<Integer, StageLayout.Spot> spots = new LinkedHashMap<>();
        Map<Group, List<Integer>> grouped = new EnumMap<>(Group.class);
        List<Integer> overflow = new ArrayList<>();
        int bodySlot = -1;
        int modeSlot = -1;
        int guideSlot = -1;
        for (Map.Entry<Integer, String> entry : parts.entrySet()) {
            int slot = entry.getKey();
            String part = entry.getValue();
            if (slot < 0 || slot >= containerSlots) {
                continue;
            }
            if (part.equals(BODY_PART) && bodySlot < 0) {
                bodySlot = slot;
            } else if (part.equals(MODE_PART) && modeSlot < 0) {
                modeSlot = slot;
            } else if (part.equals(GUIDE_PART) && guideSlot < 0) {
                guideSlot = slot;
            } else {
                Group group = group(part);
                (group == null ? overflow : grouped.computeIfAbsent(group, (Group ignored) -> new ArrayList<>())).add(slot);
            }
        }
        if (bodySlot >= 0) {
            spots.put(bodySlot, BODY);
        }
        if (modeSlot >= 0) {
            spots.put(modeSlot, MODE);
        }
        if (guideSlot >= 0) {
            spots.put(guideSlot, GUIDE);
        }
        for (List<Integer> slots : grouped.values()) {
            slots.sort(Comparator.comparingInt((Integer slot) -> order(parts.get(slot))).thenComparingInt((Integer slot) -> slot));
        }
        List<Section> sections = new ArrayList<>();
        for (int row = 0; row < ROW_Y.length; row++) {
            int right = row == 0 && guideSlot >= 0 ? GUIDE.x() - 1 - SECTION_GAP : RIGHT;
            List<Group> groups = new ArrayList<>();
            for (Group group : Group.values()) {
                if (group.row == row && grouped.containsKey(group)) {
                    groups.add(group);
                }
            }
            row(groups, grouped, body, ROW_Y[row], right, spots, sections, overflow);
        }
        int contentBottom = TOP_BOTTOM;
        if (!overflow.isEmpty()) {
            overflow.sort(Comparator.naturalOrder());
            int rows = (overflow.size() + OVERFLOW_PER_ROW - 1) / OVERFLOW_PER_ROW;
            for (int index = 0; index < overflow.size(); index++) {
                spots.put(overflow.get(index), new StageLayout.Spot(OVERFLOW_X + ((index % OVERFLOW_PER_ROW) * CELL),
                        OVERFLOW_Y + ((index / OVERFLOW_PER_ROW) * CELL)));
            }
            int across = Math.min(overflow.size(), OVERFLOW_PER_ROW);
            Box panel = new Box(OVERFLOW_X - 1 - SkinPlan.PANEL_REACH, OVERFLOW_Y - 1 - SkinPlan.PANEL_REACH,
                    (across * CELL) + (2 * SkinPlan.PANEL_REACH), (rows * CELL) + (2 * SkinPlan.PANEL_REACH));
            sections.add(new Section(Group.MORE, Group.MORE.heading(body), new Box(OVERFLOW_X, OVERFLOW_HEADING_Y,
                    RIGHT - OVERFLOW_X, TEXT_HEIGHT), panel, overflow));
            contentBottom = panel.y() + panel.height();
        }
        Box status = new Box(OVERFLOW_X, contentBottom + 4, RIGHT - OVERFLOW_X, TEXT_HEIGHT);
        int inventoryY = status.y() + TEXT_HEIGHT + 5;
        int inventoryX = ((WIDTH - (9 * CELL)) / 2) + 1;
        int height = inventoryY + (3 * CELL) + 4 + HOTBAR_TO_BOTTOM;
        return new GolemStageLayout(new StageLayout(WIDTH, height, spots, inventoryX, inventoryY), sections, bodySlot, modeSlot,
                status);
    }

    /**
     * Places {@code groups} left to right from {@link #COLUMN_X} to {@code right}. A section is as wide as its wells or its
     * heading, whichever is wider; headings give way first when the row is short, and a section whose wells still do not
     * fit sends its parts to the overflow row.
     */
    private static void row(List<Group> groups, Map<Group, List<Integer>> grouped, String body, int itemY, int right,
                            Map<Integer, StageLayout.Spot> spots, List<Section> sections, List<Integer> overflow) {
        int count = groups.size();
        int[] wells = new int[count];
        int[] widths = new int[count];
        String[] headings = new String[count];
        int total = Math.max(0, count - 1) * SECTION_GAP;
        for (int index = 0; index < count; index++) {
            Group group = groups.get(index);
            headings[index] = group.heading(body);
            wells[index] = grouped.get(group).size() * CELL;
            widths[index] = Math.max(wells[index], textWidth(headings[index]));
            total += widths[index];
        }
        int excess = total - (right - COLUMN_X);
        while (excess > 0) {
            int widest = -1;
            for (int index = 0; index < count; index++) {
                if (widths[index] > wells[index] && (widest < 0 || widths[index] - wells[index] > widths[widest] - wells[widest])) {
                    widest = index;
                }
            }
            if (widest < 0) {
                break;
            }
            widths[widest]--;
            excess--;
        }
        int x = COLUMN_X;
        for (int index = 0; index < count; index++) {
            List<Integer> slots = grouped.get(groups.get(index));
            if (x + wells[index] > right) {
                overflow.addAll(slots);
                continue;
            }
            for (int position = 0; position < slots.size(); position++) {
                spots.put(slots.get(position), new StageLayout.Spot(x + 1 + (position * CELL), itemY));
            }
            Box panel = new Box(x - SkinPlan.PANEL_REACH, itemY - 1 - SkinPlan.PANEL_REACH, wells[index] + (2 * SkinPlan.PANEL_REACH),
                    CELL + (2 * SkinPlan.PANEL_REACH));
            Box heading = new Box(x + 1, itemY - HEADING_LIFT, Math.min(widths[index], right - x - 1), TEXT_HEIGHT);
            sections.add(new Section(groups.get(index), headings[index], heading, panel, slots));
            x += widths[index] + SECTION_GAP;
        }
    }

    /** The section a known part belongs to, or null for a part this layout does not know. */
    static Group group(String part) {
        if (part.startsWith(RUNE_PREFIX) && runeIndex(part) >= 0) {
            return Group.RUNES;
        }
        return GROUPS.get(part);
    }

    private static int order(String part) {
        if (part.startsWith(RUNE_PREFIX)) {
            return runeIndex(part);
        }
        int index = 0;
        for (String known : GROUPS.keySet()) {
            if (known.equals(part)) {
                return index;
            }
            index++;
        }
        return index;
    }

    private static int runeIndex(String part) {
        try {
            return Integer.parseInt(part.substring(RUNE_PREFIX.length()));
        } catch (NumberFormatException notARune) {
            return -1;
        }
    }

    private static Map<String, Group> groups() {
        Map<String, Group> groups = new LinkedHashMap<>();
        groups.put("golem-core-0", Group.CORES);
        groups.put("golem-core-1", Group.CORES);
        groups.put("golem-masterwork", Group.CORES);
        groups.put("golem-home", Group.HOME);
        groups.put("golem-chest", Group.HOME);
        groups.put("golem-channel", Group.CHANNELS);
        groups.put("golem-combat", Group.TOGGLES);
        groups.put("golem-colossus", Group.TOGGLES);
        groups.put("golem-snow-trail", Group.TOGGLES);
        groups.put("golem-carried", Group.CARRIED);
        groups.put("golem-essence", Group.ESSENCE);
        groups.put("golem-pack", Group.ACTIONS);
        groups.put("golem-release", Group.ACTIONS);
        return groups;
    }

    /** The default font's advance for {@code text}: narrow letters and punctuation take less than the usual 6 pixels. */
    static int textWidth(String text) {
        int width = 0;
        for (int index = 0; index < text.length(); index++) {
            width += switch (text.charAt(index)) {
                case 'i', '!', '.', ',', ':', ';', '|', '\'' -> 2;
                case 'l', '`' -> 3;
                case 'I', 't', '[', ']', ' ' -> 4;
                case 'f', 'k', '<', '>', '(', ')', '{', '}', '*', '"' -> 5;
                case '@', '~' -> 7;
                default -> 6;
            };
        }
        return width;
    }

    StageLayout stage() {
        return stage;
    }

    List<Section> sections() {
        return sections;
    }

    /** The container slot under the portrait, or -1. */
    int bodySlot() {
        return bodySlot;
    }

    /** The line between the controls and the inventory that names what the golem is doing. */
    Box status() {
        return status;
    }

    int modeSlot() {
        return modeSlot;
    }
}
