package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.protocol.ClientProtocol;
import art.arcane.adapt.client.protocol.Route;
import art.arcane.adapt.client.ui.UiDraw;
import art.arcane.adapt.client.ui.UiKey;
import art.arcane.adapt.client.ui.UiKeyEvent;
import art.arcane.adapt.client.ui.kit.Button;
import art.arcane.adapt.client.ui.kit.Label;
import art.arcane.adapt.client.ui.kit.Tag;
import art.arcane.adapt.client.ui.kit.UiFrame;
import art.arcane.adapt.client.ui.kit.UiGroup;
import art.arcane.adapt.client.ui.kit.UiNode;
import art.arcane.adapt.client.ui.kit.UiRect;
import art.arcane.adapt.client.ui.kit.UiTome;
import art.arcane.adapt.client.view.CatalogIndex;
import art.arcane.adapt.client.view.MasterworkGains;
import art.arcane.adapt.client.view.MasterworkPage;
import art.arcane.adapt.client.view.MasterworkState;
import art.arcane.adapt.client.view.MasterworkView;
import art.arcane.adapt.client.view.PlayerView;
import art.arcane.adapt.client.view.SkillLineView;
import art.arcane.adapt.client.view.SkillView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What masterworking a skill gives this player, before and after they do, in the skill's book: the sections of
 * {@link MasterworkPage}, each a heading over its entries, an entry the medallion the mutation spread uses with its
 * name and value beside it and its lines under them. The perk and what the masterwork closes off keep to the first
 * page, over the action at its foot, while the levels and groups turn beside them. The action is Masterwork while the
 * skill is offered, which asks again on the first press and masterworks on the second; the level it needs below that;
 * Masterworked once done, and in debug mode the undo, which takes two presses too.
 */
public final class MasterworkScreen extends AdaptScreen {
    /** The id of the Masterwork button. */
    static final String MASTERWORK = "action:masterwork";
    /** The id of the debug-mode undo. */
    static final String UNMASTERWORK = "action:unmasterwork";
    static final String STATUS = "masterwork:status";
    /** Space above an entry. */
    static final int ENTRY_GAP = 3;

    private final String skillId;
    private final Label notice = new Label("notice", "").setWrap(true);
    private final List<UiNode> kept = new ArrayList<>();
    private final List<UiNode> closing = new ArrayList<>();
    private final List<UiNode> turning = new ArrayList<>();
    private final Actions actions;
    private final Button masterwork;
    private final Button undo;
    private final Label status = new Label(STATUS, "");
    private List<MasterworkPage.Section> shown = List.of();
    private MasterworkState state = MasterworkState.HIDDEN;
    private boolean armed;
    private boolean undoArmed;

    MasterworkScreen(ScreenRouter router, Route.Masterwork route) {
        super(ScreenText.MASTERWORK.text(), route, router);
        skillId = route.skillId();
        masterwork = new Button(MASTERWORK, ScreenText.MASTERWORK.text(), Button.Style.PRIMARY, this::pressMasterwork);
        undo = new Button(UNMASTERWORK, ScreenText.UNMASTERWORK.text(), this::pressUndo);
        actions = new Actions(masterwork, status, new Tag("tag:debug", ScreenText.DEBUG_TAG.text(), Palette.lock()), undo);
        refresh();
    }

    @Override
    protected String themeSkill() {
        return skillId;
    }

    @Override
    protected String probeKind() {
        return "adapt-masterwork";
    }

    @Override
    protected boolean turnsOpen() {
        return true;
    }

    @Override
    protected void describe(Map<String, String> values) {
        super.describe(values);
        values.put("skill", skillId);
        values.put("state", state.name());
        values.put("sections", Integer.toString(shown.size()));
        values.put("armed", Boolean.toString(armed));
        values.put("undo", Boolean.toString(undo.visible()));
        values.put("undoArmed", Boolean.toString(undoArmed));
    }

    @Override
    protected void compose(Flow flow, UiDraw metrics, int width) {
        flow.holdPitch();
        flow.pinFirstPage();
        flow.add(notice);
        pour(flow, kept);
        boolean beside = tall(kept, width, metrics) + tall(closing, width, metrics)
                + (actions.visible() ? PAGE_GAP + actions.preferredHeight(width, metrics) : 0) <= flow.height();
        if (beside) {
            pour(flow, closing);
        }
        if (actions.visible()) {
            flow.foot(actions);
        }
        if (!turning.isEmpty() || !beside) {
            flow.nextPage();
            pour(flow, turning);
            if (!beside) {
                pour(flow, closing);
            }
        }
    }

    /** The height {@code blocks} take poured down a page {@code width} wide, each with the gap above it. */
    private static int tall(List<UiNode> blocks, int width, UiDraw metrics) {
        int height = 0;
        for (UiNode block : blocks) {
            height += (block instanceof SectionHeading ? SECTION_GAP : ENTRY_GAP) + block.preferredHeight(width, metrics);
        }
        return height;
    }

    private static void pour(Flow flow, List<UiNode> blocks) {
        for (UiNode block : blocks) {
            if (block instanceof SectionHeading) {
                flow.heading(block);
            } else {
                flow.add(block, ENTRY_GAP);
            }
        }
    }

    @Override
    public boolean keyPressed(UiKeyEvent event) {
        if (event.key() == UiKey.ESCAPE && (armed || undoArmed) && overlays().isEmpty()) {
            armed = false;
            undoArmed = false;
            refresh();
            return true;
        }
        return super.keyPressed(event);
    }

    private void pressMasterwork() {
        if (state != MasterworkState.AVAILABLE || pending()) {
            return;
        }
        if (!armed) {
            armed = true;
            refresh();
            return;
        }
        armed = false;
        send("masterwork", ScreenText.MASTERWORK.text(), () -> router().actions().masterwork(skillId));
        refresh();
    }

    private void pressUndo() {
        if (!undo.visible() || pending()) {
            return;
        }
        if (!undoArmed) {
            undoArmed = true;
            refresh();
            return;
        }
        undoArmed = false;
        send("unmasterwork", ScreenText.UNMASTERWORK.text(), () -> router().actions().unmasterwork(skillId));
        refresh();
    }

    @Override
    protected void refresh() {
        updatePath();
        CatalogIndex catalog = router().index();
        PlayerView player = router().state().player();
        SkillView skill = catalog == null ? null : catalog.skill(skillId);
        SkillLineView line = player == null ? null : CatalogIndex.line(player, skillId);
        state = line == null ? MasterworkState.HIDDEN : line.masterwork();
        if (skill == null || player == null || !state.shown() || state == MasterworkState.MUTATED) {
            notice.setText(catalog == null || player == null ? ScreenText.WAITING.text()
                    : state == MasterworkState.MUTATED ? ScreenText.MASTERWORK_MUTATED.text() : ScreenText.UNAVAILABLE.text());
            notice.setVisible(true);
            shown = List.of();
            kept.clear();
            closing.clear();
            turning.clear();
            actions.setVisible(false);
            armed = false;
            undoArmed = false;
            return;
        }
        notice.setVisible(false);
        setTheme(router().theme().withAccent(Palette.accent(skill.color())));
        MasterworkView rules = catalog.catalog().masterwork();
        MasterworkView.Entry entry = rules.entry(skillId);
        setPageTitle(entry == null || entry.title().isEmpty() ? skill.name() : entry.title());
        List<MasterworkPage.Section> sections = MasterworkPage.of(MasterworkGains.of(skill, rules, player.adaptationLevels()), WORDS,
                state == MasterworkState.MASTERWORKED);
        if (!sections.equals(shown)) {
            shown = sections;
            rebuild();
        }
        boolean done = state == MasterworkState.MASTERWORKED;
        if (state != MasterworkState.AVAILABLE) {
            armed = false;
        }
        boolean undoable = done && player.access().debug() && router().state().version() >= ClientProtocol.MASTERWORK_PAGE_VERSION;
        if (!undoable) {
            undoArmed = false;
        }
        actions.setVisible(true);
        masterwork.setVisible(!done);
        masterwork.setText(armed ? ScreenText.MASTERWORK_CONFIRM.text() : ScreenText.MASTERWORK.text());
        masterwork.setEnabled(state == MasterworkState.AVAILABLE && !pending());
        status.setVisible(done || state == MasterworkState.LEVEL_TOO_LOW);
        status.setText(done ? ScreenText.MASTERWORKED.text() : ScreenText.LEVEL.text(rules.requiredLevel()));
        status.setColor(done ? MasterworkMark.gold() : Palette.muted());
        actions.setDebug(undoable);
        undo.setText(undoArmed ? ScreenText.UNMASTERWORK_CONFIRM.text() : ScreenText.UNMASTERWORK.text());
        undo.setEnabled(!pending());
        requestLayout();
    }

    /**
     * One heading and one row per entry for every section showing: the perk keeps to the first page with the action, and
     * what the masterwork closes off with it while the page has the height, else after the rest that turns beside it.
     */
    private void rebuild() {
        kept.clear();
        closing.clear();
        turning.clear();
        for (MasterworkPage.Section section : shown) {
            String key = section.kind().name().toLowerCase(Locale.ROOT);
            List<UiNode> blocks = switch (section.kind()) {
                case PERK -> kept;
                case CLOSES -> closing;
                default -> turning;
            };
            blocks.add(new SectionHeading("masterwork:section:" + key, section.heading()));
            for (MasterworkPage.Entry entry : section.entries()) {
                blocks.add(new EntryRow("masterwork:" + key + ":" + entry.id(), entry));
            }
        }
    }

    /** The page's words from the client's language. */
    static final MasterworkPage.Words WORDS = new MasterworkPage.Words() {
        @Override
        public String heading(MasterworkPage.Kind kind, MasterworkGains gains) {
            return switch (kind) {
                case PERK -> ScreenText.MASTERWORK_PERK.text();
                case LEVELS -> gains.bonusLevels() > 0 ? ScreenText.MASTERWORK_BONUS.text(gains.bonusLevels())
                        : ScreenText.MASTERWORK_ADAPTATIONS.text();
                case GROUPS -> ScreenText.MASTERWORK_GROUPED.text(gains.groups().size());
                case WHEN_LEARNED -> ScreenText.MASTERWORK_WHEN_LEARNED.text();
                case CLOSES -> ScreenText.MASTERWORK_CLOSES.text();
            };
        }

        @Override
        public String closes(String id) {
            return MasterworkPage.NO_MUTATION.equals(id) ? ScreenText.MASTERWORK_NO_MUTATION.text() : ScreenText.PERMANENT.text();
        }

        @Override
        public String noChange() {
            return ScreenText.MASTERWORK_NO_GAIN.text();
        }

        @Override
        public String cap(String level) {
            return ScreenText.MASTERWORK_CAP.text(level);
        }

        @Override
        public String pastMax() {
            return ScreenText.MASTERWORK_PAST_MAX.text();
        }

        @Override
        public String numeral(int level) {
            return level <= 0 ? "0" : ScreenText.roman(level);
        }
    };

    /**
     * One entry: its medallion, its name and value on the line beside it, and its lines wrapped under them at the
     * name's left edge.
     */
    static final class EntryRow extends UiGroup {
        private static final int GAP = 4;
        private static final int LINE_GAP = 1;
        /** Ends the colour of the line before, so each line starts in the label's own. */
        private static final String LINE_START = "§r";

        private final MasterworkPage.Entry entry;
        private final SpreadToken token;
        private final Label lines;

        EntryRow(String id, MasterworkPage.Entry entry) {
            super(id);
            this.entry = entry;
            token = add(new SpreadToken(id + ":token").show(entry.token(), switch (entry.tone()) {
                case GAIN -> SpreadToken.Look.GAIN;
                case STILL -> SpreadToken.Look.TOOL;
                case CLOSED -> SpreadToken.Look.LOST;
            }));
            lines = add(new Label(id + ":lines", String.join("\n" + LINE_START, entry.lines())).setWrap(true));
            lines.setColor(Palette.muted());
            lines.setVisible(!entry.lines().isEmpty());
        }

        MasterworkPage.Entry entry() {
            return entry;
        }

        @Override
        public String kind() {
            return "masterwork-entry";
        }

        @Override
        public String label() {
            return entry.value().isEmpty() ? entry.name() : entry.name() + " " + entry.value();
        }

        @Override
        public void describe(Map<String, String> values) {
            values.put("tone", entry.tone().name());
            values.put("value", entry.value());
        }

        private static int textWidth(int width) {
            return Math.max(1, width - UiTome.TOKEN - GAP);
        }

        @Override
        public int preferredHeight(int width, UiDraw metrics) {
            int text = metrics.lineHeight();
            if (lines.visible()) {
                text += LINE_GAP + lines.preferredHeight(textWidth(width), metrics);
            }
            return Math.max(UiTome.TOKEN, text);
        }

        @Override
        protected void layout(UiDraw metrics) {
            UiRect box = bounds();
            token.place(new UiRect(box.x(), box.y(), UiTome.TOKEN, UiTome.TOKEN), metrics);
            if (!lines.visible()) {
                lines.place(UiRect.EMPTY, metrics);
                return;
            }
            int x = box.x() + UiTome.TOKEN + GAP;
            int y = box.y() + metrics.lineHeight() + LINE_GAP;
            lines.place(new UiRect(x, y, textWidth(box.width()), Math.max(0, box.bottom() - y)), metrics);
        }

        @Override
        protected void paint(UiFrame frame) {
            UiDraw draw = frame.draw();
            UiRect box = bounds();
            int x = box.x() + UiTome.TOKEN + GAP;
            int y = lines.visible() ? box.y() : box.y() + (UiTome.TOKEN - draw.lineHeight()) / 2 + 1;
            int ink = switch (entry.tone()) {
                case GAIN -> frame.theme().text();
                case STILL -> Palette.muted();
                case CLOSED -> Palette.bad();
            };
            draw.text(entry.name(), x, y, ink, false);
            if (!entry.value().isEmpty()) {
                draw.text(entry.value(), x + draw.textWidth(entry.name()) + GAP * 2, y,
                        entry.tone() == MasterworkPage.Tone.GAIN ? MasterworkMark.gold() : Palette.muted(), false);
            }
        }
    }

    /** The action row: Masterwork and what stands beside it, then, in debug mode, the tag and the undo. */
    private static final class Actions extends UiGroup {
        private static final int GAP = 4;

        private final Button masterwork;
        private final Label status;
        private final Tag tag;
        private final Button undo;

        private Actions(Button masterwork, Label status, Tag tag, Button undo) {
            super("masterwork:actions");
            this.masterwork = add(masterwork);
            this.status = add(status);
            this.tag = add(tag);
            this.undo = add(undo);
        }

        void setDebug(boolean debug) {
            tag.setVisible(debug);
            undo.setVisible(debug);
        }

        @Override
        public int preferredHeight(int width, UiDraw metrics) {
            int row = services().theme().controlHeight();
            return wraps(width, metrics) ? row * 2 + GAP : row;
        }

        /** Whether the undo needs a line of its own under the state at {@code width}. */
        private boolean wraps(int width, UiDraw metrics) {
            if (!undo.visible()) {
                return false;
            }
            int wanted = 0;
            for (UiNode node : List.of(masterwork, status, tag, undo)) {
                if (node.visible()) {
                    wanted += node.preferredWidth(metrics) + GAP;
                }
            }
            return wanted - GAP > width;
        }

        @Override
        protected void layout(UiDraw metrics) {
            UiRect box = bounds();
            boolean wraps = wraps(box.width(), metrics);
            int row = wraps ? (box.height() - GAP) / 2 : box.height();
            int x = box.x();
            int y = box.y();
            for (UiNode node : List.of(masterwork, status, tag, undo)) {
                if (!node.visible()) {
                    node.place(UiRect.EMPTY, metrics);
                    continue;
                }
                if (wraps && node == undo) {
                    x = box.x();
                    y += row + GAP;
                }
                int width = Math.max(0, Math.min(box.right() - x, node.preferredWidth(metrics)));
                node.place(new UiRect(x, y, width, row), metrics);
                x += width + GAP;
            }
        }
    }
}
