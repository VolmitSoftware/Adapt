package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.protocol.ClientProtocol;
import art.arcane.adapt.client.protocol.Route;
import art.arcane.adapt.client.ui.UiDraw;
import art.arcane.adapt.client.ui.UiMouseEvent;
import art.arcane.adapt.client.ui.UiMouseButton;
import art.arcane.adapt.client.ui.UiKey;
import art.arcane.adapt.client.ui.UiKeyEvent;
import art.arcane.adapt.client.ui.kit.Button;
import art.arcane.adapt.client.ui.kit.Label;
import art.arcane.adapt.client.ui.kit.LegacyText;
import art.arcane.adapt.client.ui.kit.Snackbar;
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
import art.arcane.adapt.client.view.MasteryView;
import art.arcane.adapt.client.view.SkillView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What masterworking a skill gives this player, before and after they do, in the skill's book: the sections of
 * {@link MasterworkPage}, each a heading over its entries, an entry the medallion the mutation spread uses with its
 * name and value beside it and its lines under them. The Masteries share one heading, each a {@link MasteryCard} over
 * the adaptations it binds, and the capstone is a card under its own. The perk and what the masterwork closes off keep
 * to the first page, over the action at its foot, while the rest turns beside them. The action is Masterwork while the
 * skill is offered, which asks again on the first press and masterworks on the second; the level it needs below that;
 * Masterworked once done, and in debug mode the undo, which takes two presses too.
 */
public final class MasterworkScreen extends AdaptScreen {
    /** The id of the Masterwork button. */
    static final String MASTERWORK = "action:masterwork";
    /** How many times the slip's size a masterwork is heralded at, larger than a learned level since it is the item's reveal. */
    static final int HERALD_SCALE = 3;
    /** The id of the debug-mode undo. */
    static final String UNMASTERWORK = "action:unmasterwork";
    static final String STATUS = "masterwork:status";
    /** The id of the cost line over the action. */
    static final String COST = "masterwork:cost";
    /** The id of the line over the action saying what the masterwork closes off. */
    static final String CLOSES = "masterwork:closes";
    /** Space above an entry. */
    static final int ENTRY_GAP = 3;

    private final String skillId;
    private final Label notice = new Label("notice", "").setWrap(true);
    private final List<UiNode> kept = new ArrayList<>();
    private final List<UiNode> turning = new ArrayList<>();
    private final Label cost = new Label(COST, "").setWrap(true).setColor(Palette.muted());
    private final Label closes = new Label(CLOSES, "").setWrap(true).setColor(Palette.bad());
    private final Actions actions;
    private final Foot foot;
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
        foot = new Foot(cost, closes, actions);
        refresh();
    }

    @Override
    protected String themeSkill() {
        return skillId;
    }

    @Override
    protected Snackbar.Herald herald(String action) {
        return "masterwork".equals(action) ? new Snackbar.Herald(MasterworkMark.gold(), true, HERALD_SCALE) : null;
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
        boolean beside = !foot.visible() || tall(kept, width, metrics) + PAGE_GAP + foot.preferredHeight(width, metrics) <= flow.height();
        if (beside) {
            pour(flow, kept);
        }
        if (foot.visible()) {
            flow.foot(foot);
        }
        if (!turning.isEmpty() || !beside) {
            flow.nextPage();
            if (!beside) {
                pour(flow, kept);
            }
            pour(flow, turning);
        }
    }

    /** The height {@code blocks} take poured down a page {@code width} wide, each with the gap above it. */
    private static int tall(List<UiNode> blocks, int width, UiDraw metrics) {
        int height = 0;
        for (UiNode block : blocks) {
            height += (block instanceof SectionHeading ? SECTION_GAP : gap(block)) + block.preferredHeight(width, metrics);
        }
        return height;
    }

    /** The space above {@code block}, a row or a card. */
    private static int gap(UiNode block) {
        return block instanceof MasteryCard ? Card.GAP : ENTRY_GAP;
    }

    private static void pour(Flow flow, List<UiNode> blocks) {
        for (UiNode block : blocks) {
            if (block instanceof SectionHeading) {
                flow.heading(block);
            } else {
                flow.add(block, gap(block));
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
            turning.clear();
            foot.setVisible(false);
            armed = false;
            undoArmed = false;
            return;
        }
        notice.setVisible(false);
        setTheme(router().theme().withAccent(Palette.accent(skill.color())));
        MasterworkView rules = catalog.catalog().masterwork();
        MasterworkView.Entry entry = rules.entry(skillId);
        setPageTitle(entry == null || entry.title().isEmpty() ? skill.name() : entry.title());
        List<MasterworkPage.Section> sections = MasterworkPage.of(MasterworkGains.of(skill, rules, player), WORDS,
                state == MasterworkState.MASTERWORKED, rules.requiredLevel());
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
        foot.setVisible(true);
        cost.setVisible(!done && !cost.text().isEmpty());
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
     * One heading and one row per entry for every section showing, one heading over all the Masteries, and a card for
     * each Mastery and the capstone; the perk on the first page and the rest turning beside it. What the masterwork
     * costs and closes off are not rows: each is one line over the action, so they stay where the player presses
     * Masterwork.
     */
    private void rebuild() {
        kept.clear();
        turning.clear();
        cost.setText("");
        closes.setText("");
        boolean masteries = false;
        for (MasterworkPage.Section section : shown) {
            if (section.kind() == MasterworkPage.Kind.COST) {
                cost.setText(section.heading() + ": " + joined(section, true));
                continue;
            }
            if (section.kind() == MasterworkPage.Kind.CLOSES) {
                closes.setText(joined(section, false));
                continue;
            }
            String key = section.kind().name().toLowerCase(Locale.ROOT);
            List<UiNode> blocks = section.kind() == MasterworkPage.Kind.PERK ? kept : turning;
            boolean mastery = section.kind() == MasterworkPage.Kind.MASTERY;
            if (!mastery || !masteries) {
                blocks.add(new SectionHeading("masterwork:section:" + key, section.heading()));
            }
            masteries |= mastery;
            if (mastery || section.kind() == MasterworkPage.Kind.CAPSTONE) {
                MasterworkPage.Entry head = section.entries().get(0);
                String menu = menu(head);
                MasteryCard card = menu != null
                        ? new MasteryCard("masterwork:" + key + ":" + head.id(), head, menu, openMenu(head))
                        : new MasteryCard("masterwork:" + key + ":" + head.id(), head, ScreenText.MASTERWORK_BUY.text(), buy(head));
                for (MasterworkPage.Entry member : section.entries().subList(1, section.entries().size())) {
                    card.member("masterwork:" + key + ":" + member.id(), member, open(member));
                }
                blocks.add(card);
                continue;
            }
            for (MasterworkPage.Entry entry : section.entries()) {
                blocks.add(new EntryRow("masterwork:" + key + ":" + entry.id(), entry, open(entry)));
            }
        }
    }

    /** What Buy does on {@code entry}, a Mastery or the capstone, while it is for sale; null otherwise. */
    private Runnable buy(MasterworkPage.Entry entry) {
        if (entry.tone() != MasterworkPage.Tone.OFFER) {
            return null;
        }
        String mastery = MasterworkPage.CAPSTONE.equals(entry.id()) ? "" : entry.id().substring(MasterworkPage.MASTERY.length());
        return () -> {
            if (!pending()) {
                send("mastery", entry.name(), () -> router().actions().buyMastery(skillId, mastery));
            }
        };
    }

    /** The label of the own menu of the bought Mastery {@code entry} names, or null when it has none. */
    private String menu(MasterworkPage.Entry entry) {
        CatalogIndex catalog = router().index();
        SkillView skill = catalog == null ? null : catalog.skill(skillId);
        if (skill == null || entry.tone() != MasterworkPage.Tone.GAIN || !entry.id().startsWith(MasterworkPage.MASTERY)
                || router().state().version() < ClientProtocol.MASTERY_MENU_VERSION) {
            return null;
        }
        String id = entry.id().substring(MasterworkPage.MASTERY.length());
        for (MasteryView mastery : skill.masteries()) {
            if (mastery.id().equals(id) && !mastery.menu().isEmpty()) {
                return mastery.menu();
            }
        }
        return null;
    }

    /** Asks the server to open the own menu of the bought Mastery {@code entry} names; it answers by opening it. */
    private Runnable openMenu(MasterworkPage.Entry entry) {
        String mastery = entry.id().substring(MasterworkPage.MASTERY.length());
        return () -> {
            if (!pending()) {
                router().actions().openMastery(skillId, mastery);
            }
        };
    }

    /** What a click on {@code entry} does: opens the adaptation it names, if the catalog holds it. */
    private Runnable open(MasterworkPage.Entry entry) {
        CatalogIndex catalog = router().index();
        return catalog == null || catalog.adaptation(entry.id()) == null ? null : () -> router().open(new Route.Adaptation(entry.id()));
    }

    /** A section's entries on one line, each name with its value after it when {@code valued}. */
    private static String joined(MasterworkPage.Section section, boolean valued) {
        List<String> parts = new ArrayList<>(section.entries().size());
        for (MasterworkPage.Entry entry : section.entries()) {
            parts.add(valued && !entry.value().isEmpty() ? entry.name() + " " + entry.value() : entry.name());
        }
        return String.join(" · ", parts);
    }

    /** The page's words from the client's language. */
    static final MasterworkPage.Words WORDS = new MasterworkPage.Words() {
        @Override
        public String heading(MasterworkPage.Kind kind, MasterworkGains gains) {
            return switch (kind) {
                case PERK -> ScreenText.MASTERWORK_PERK.text();
                case LEVELS -> gains.bonusLevels() > 0 ? ScreenText.MASTERWORK_BONUS.text(gains.bonusLevels())
                        : ScreenText.MASTERWORK_ADAPTATIONS.text();
                case MASTERY -> ScreenText.MASTERWORK_MASTERIES.text();
                case CAPSTONE -> ScreenText.MASTERWORK_CAPSTONE.text();
                case WHEN_LEARNED -> ScreenText.MASTERWORK_WHEN_LEARNED.text();
                case COST -> ScreenText.MASTERWORK_COST.text();
                case CLOSES -> ScreenText.MASTERWORK_CLOSES.text();
            };
        }

        @Override
        public String cost(String id) {
            return MasterworkPage.COST_LEVEL.equals(id) ? ScreenText.MASTERWORK_COST_LEVEL.text() : ScreenText.MASTERWORK_COST_KNOWLEDGE.text();
        }

        @Override
        public String closes(String id) {
            return MasterworkPage.NO_MUTATION.equals(id) ? ScreenText.MASTERWORK_NO_MUTATION.text() : ScreenText.PERMANENT.text();
        }

        @Override
        public String state(MasterworkGains.State state, int cost) {
            return switch (state) {
                case BOUGHT -> ScreenText.MASTERWORK_OWNED.text();
                case AVAILABLE -> ScreenText.MASTERWORK_PRICE.text(cost);
                case KNOWLEDGE -> ScreenText.MASTERWORK_NEED_KNOWLEDGE.text(cost);
                case MASTERIES -> ScreenText.MASTERWORK_NEED_MASTERIES.text();
                case LOCKED -> ScreenText.MASTERWORK_LOCKED.text(cost);
            };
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
     * One entry: its medallion, its name and value on the line beside it, or the value on a line of its own under the
     * name when both do not fit one, and its lines wrapped under them at the name's left edge.
     */
    static final class EntryRow extends UiGroup {
        private static final int GAP = 4;
        private static final int LINE_GAP = 1;
        /** Ends the colour of the line before, so each line starts in the label's own. */
        private static final String LINE_START = "§r";

        private final MasterworkPage.Entry entry;
        private final SpreadToken token;
        private final Label value;
        private final Label lines;
        private final Runnable open;
        private int nameTop;

        EntryRow(String id, MasterworkPage.Entry entry, Runnable open) {
            super(id);
            this.entry = entry;
            this.open = open;
            token = add(new SpreadToken(id + ":token").show(entry.token(), switch (entry.tone()) {
                case GAIN -> SpreadToken.Look.GAIN;
                case OFFER -> SpreadToken.Look.MUTATED;
                case STILL -> SpreadToken.Look.TOOL;
                case CLOSED -> SpreadToken.Look.LOST;
            }).opens(open));
            value = add(new Label(id + ":value", entry.value())
                    .setColor(entry.tone() == MasterworkPage.Tone.GAIN ? MasterworkMark.gold() : Palette.muted()));
            value.setVisible(!entry.value().isEmpty());
            lines = add(new Label(id + ":lines", String.join("\n" + LINE_START, entry.lines())).setWrap(true));
            lines.setColor(Palette.muted());
            lines.setVisible(!entry.lines().isEmpty());
        }

        MasterworkPage.Entry entry() {
            return entry;
        }

        SpreadToken token() {
            return token;
        }

        @Override
        public boolean hittable() {
            return open != null;
        }

        @Override
        public boolean mousePressed(UiMouseEvent event) {
            if (open == null || event.button() != UiMouseButton.LEFT) {
                return false;
            }
            open.run();
            return true;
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

        /** Whether the value needs a line of its own under the name, the text being {@code width} wide. */
        private boolean valueBelow(int width, UiDraw metrics) {
            return value.visible() && metrics.textWidth(entry.name()) + GAP * 2 + metrics.textWidth(entry.value()) > width;
        }

        @Override
        public int preferredHeight(int width, UiDraw metrics) {
            int text = metrics.lineHeight() * (valueBelow(textWidth(width), metrics) ? 2 : 1);
            if (lines.visible()) {
                text += LINE_GAP + lines.preferredHeight(textWidth(width), metrics);
            }
            return Math.max(UiTome.TOKEN, text);
        }

        @Override
        protected void layout(UiDraw metrics) {
            UiRect box = bounds();
            token.place(new UiRect(box.x(), box.y(), UiTome.TOKEN, UiTome.TOKEN), metrics);
            int x = box.x() + UiTome.TOKEN + GAP;
            int width = textWidth(box.width());
            int line = metrics.lineHeight();
            boolean below = valueBelow(width, metrics);
            int text = line * (below ? 2 : 1);
            nameTop = lines.visible() ? box.y() : box.y() + (UiTome.TOKEN - text) / 2;
            if (!value.visible()) {
                value.place(UiRect.EMPTY, metrics);
            } else if (below) {
                value.place(new UiRect(x, nameTop + line, width, line), metrics);
            } else {
                int after = metrics.textWidth(entry.name()) + GAP * 2;
                value.place(new UiRect(x + after, nameTop, Math.max(1, width - after), line), metrics);
            }
            if (!lines.visible()) {
                lines.place(UiRect.EMPTY, metrics);
                return;
            }
            int y = nameTop + text + LINE_GAP;
            lines.place(new UiRect(x, y, width, Math.max(0, box.bottom() - y)), metrics);
        }

        @Override
        protected void paint(UiFrame frame) {
            UiDraw draw = frame.draw();
            UiRect box = bounds();
            int x = box.x() + UiTome.TOKEN + GAP;
            int ink = switch (entry.tone()) {
                case GAIN -> frame.theme().text();
                case OFFER -> frame.theme().accent();
                case STILL -> Palette.muted();
                case CLOSED -> Palette.bad();
            };
            draw.text(LegacyText.truncate(draw, entry.name(), textWidth(box.width())), x, nameTop + 1, ink, false);
        }
    }

    /** What stays at the foot of the first page: the cost, what the masterwork closes off, then the action row. */
    private static final class Foot extends UiGroup {
        private static final int GAP = 2;

        private final Label cost;
        private final Label closes;
        private final Actions actions;

        private Foot(Label cost, Label closes, Actions actions) {
            super("masterwork:foot");
            this.cost = add(cost);
            this.closes = add(closes);
            this.actions = add(actions);
        }

        @Override
        public int preferredHeight(int width, UiDraw metrics) {
            int height = actions.preferredHeight(width, metrics);
            for (Label line : List.of(cost, closes)) {
                if (line.visible()) {
                    height += line.preferredHeight(width, metrics) + GAP;
                }
            }
            return height;
        }

        @Override
        protected void layout(UiDraw metrics) {
            UiRect box = bounds();
            int y = box.y();
            for (Label line : List.of(cost, closes)) {
                if (!line.visible()) {
                    line.place(UiRect.EMPTY, metrics);
                    continue;
                }
                int height = line.preferredHeight(box.width(), metrics);
                line.place(new UiRect(box.x(), y, box.width(), height), metrics);
                y += height + GAP;
            }
            actions.place(new UiRect(box.x(), y, box.width(), Math.max(0, box.bottom() - y)), metrics);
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
