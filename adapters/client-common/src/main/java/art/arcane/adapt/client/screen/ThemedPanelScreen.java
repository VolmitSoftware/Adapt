package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.protocol.HintKind;
import art.arcane.adapt.client.protocol.PanelDress;
import art.arcane.adapt.client.protocol.PanelTile;
import art.arcane.adapt.client.protocol.PanelView;
import art.arcane.adapt.client.protocol.TileRole;
import art.arcane.adapt.client.ui.UiDraw;
import art.arcane.adapt.client.ui.UiHost;
import art.arcane.adapt.client.ui.UiKey;
import art.arcane.adapt.client.ui.UiKeyEvent;
import art.arcane.adapt.client.ui.UiMouseEvent;
import art.arcane.adapt.client.ui.kit.LegacyText;
import art.arcane.adapt.client.ui.kit.Popover;
import art.arcane.adapt.client.ui.kit.TextBox;
import art.arcane.adapt.client.ui.kit.UiNode;
import art.arcane.adapt.client.ui.kit.UiRect;
import art.arcane.adapt.client.view.CatalogIndex;
import art.arcane.adapt.client.view.SkillView;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;

/**
 * A server menu dressed as an Adapt page: a LIST or FORM {@link PanelView} with a {@link PanelDress}. It is the open
 * book of the skill pages in the kit of the dress's skill, found as the skill pages find theirs (the plain book when
 * themes are off or the skill has none), with the menu's breadcrumb and title on the ribbon beside back. The HEADER
 * tile is the page's identity and its lines run under it; with one, the identity keeps the left page of a spread while
 * the rest turns on the right, and without one the last leaf shares its blocks evenly between its pages. ACTION tiles are icon controls in the header; ENTRY and NAVIGATION tiles are entries with
 * their value under the name and the dress's bar; SETTING and the other tiles are the generic panel's rows with their
 * real controls; sections get headings in slot order; an INFO tile alone is the empty state. The arrows at the foot
 * turn the leaves and, past the last or the first, the server's pages, whose number stands at the foot. Escape and E
 * close, Backspace and back go back. Every input reaches the server as the generic panel sends it: the chest's click
 * on the slot, typed values as input, and the close.
 */
public final class ThemedPanelScreen extends AdaptScreen implements PanelScreen {
    static final int ROW_GAP = 1;
    /** The least lines the identity's lore keeps before its box scrolls. */
    private static final int LORE_LINES = 3;

    private final PanelPageInputs inputs;
    private final PanelParts.Identity identity = new PanelParts.Identity();
    private final TextBox lore = new TextBox("identity.lore", "");
    private final PanelParts.Empty empty = new PanelParts.Empty();
    private final Map<Integer, PanelEntry> entries = new TreeMap<>();
    private final Map<Integer, PanelParts.ActionMark> marks = new TreeMap<>();
    private final Map<String, SectionHeading> headings = new HashMap<>();
    private final Map<String, Integer> chromeSlots = new LinkedHashMap<>();
    private final List<Part> body = new ArrayList<>();
    private final MarkInput markInput = new MarkInput();
    private PanelView view;
    private PanelTile header;
    private boolean silent;
    private int landing;
    private boolean toLast;

    /** One block of the page's body in reading order: a heading keeps with what follows it. */
    private record Part(UiNode node, boolean heading) {
    }

    /** {@code inputs} gives the page the panel side's inputs, which read the view and the anchors from the page. */
    public ThemedPanelScreen(ScreenRouter router, PanelView view, Function<ThemedPanelScreen, PanelPageInputs> inputs) {
        super(view.title(), router);
        this.view = Objects.requireNonNull(view, "view");
        this.inputs = Objects.requireNonNull(inputs.apply(this), "inputs");
        refresh();
    }

    @Override
    public int sessionId() {
        return view.sessionId();
    }

    @Override
    public PanelView view() {
        return view;
    }

    @Override
    public void apply(PanelView next) {
        Objects.requireNonNull(next, "view");
        if (next.sessionId() != view.sessionId() || next.revision() < view.revision()) {
            return;
        }
        view = next;
        if (landing != 0) {
            toLast = landing < 0;
            landing = 0;
            restart();
        }
        refresh();
        requestLayout();
    }

    @Override
    public void markSilent() {
        silent = true;
    }

    @Override
    public void closeSilently() {
        silent = true;
        close();
    }

    /** The entry of {@code slot}, or null. */
    PanelEntry entry(int slot) {
        return entries.get(slot);
    }

    /** The header control of {@code slot}, or null. */
    PanelParts.ActionMark mark(int slot) {
        return marks.get(slot);
    }

    /** The control on the generic row of {@code slot}, or null. */
    UiNode control(int slot) {
        return inputs.control(slot);
    }

    Popover editor() {
        return inputs.editor();
    }

    /** Where an editor for {@code slot} points: its header control, its entry's actions button or its row's control. */
    public UiRect anchorOf(int slot) {
        PanelParts.ActionMark mark = marks.get(slot);
        if (mark != null) {
            return mark.bounds();
        }
        PanelEntry entry = entries.get(slot);
        if (entry != null) {
            return entry.moreButton() != null ? entry.moreButton().bounds() : entry.bounds();
        }
        UiNode control = inputs.control(slot);
        return control == null ? null : control.bounds();
    }

    PanelParts.Identity identity() {
        return identity;
    }

    PanelParts.Empty emptyState() {
        return empty;
    }

    /** The page's body blocks in reading order, the identity aside. */
    List<UiNode> bodyNodes() {
        List<UiNode> nodes = new ArrayList<>();
        for (Part part : body) {
            nodes.add(part.node());
        }
        return nodes;
    }

    @Override
    protected String themeSkill() {
        PanelDress dress = view.dress();
        return dress == null || dress.theme().isEmpty() ? null : dress.theme();
    }

    @Override
    protected String probeKind() {
        return "panel";
    }

    @Override
    protected String probeTitle() {
        return view.title();
    }

    @Override
    protected void describe(Map<String, String> state) {
        super.describe(state);
        state.put("sessionId", Integer.toString(view.sessionId()));
        state.put("revision", Integer.toString(view.revision()));
        state.put("layout", view.layout().name());
        String skill = themeSkill();
        state.put("theme", skill == null ? "" : skill);
    }

    @Override
    protected void refresh() {
        sync();
        setTheme(router().theme().withAccent(accent()));
        lore.setColor(theme().textMuted());
    }

    /** The ink of the dress's skill as its pages write it, or the book's own accent for the plain book. */
    private int accent() {
        String key = themeSkill();
        CatalogIndex index = router().index();
        if (key == null || index == null) {
            return router().theme().accent();
        }
        SkillView skill = index.skill(key);
        Id id = skill == null ? Id.tryParseAdapt(key) : null;
        if (id != null && Id.ADAPT.equals(id.namespace())) {
            skill = index.skill(id.path());
        }
        return skill == null ? router().theme().accent() : Palette.accent(skill.color());
    }

    private void sync() {
        UiHost host = host();
        chromeSlots.clear();
        header = null;
        List<PanelTile> tiles = new ArrayList<>(view.tiles());
        tiles.sort(Comparator.comparingInt(PanelTile::slot));
        List<PanelTile> rest = new ArrayList<>();
        List<PanelTile> controls = new ArrayList<>();
        for (PanelTile tile : tiles) {
            String target = inputs.chromeTarget(tile);
            if (tile.role() == TileRole.DECORATION) {
                continue;
            }
            if (target != null) {
                chromeSlots.putIfAbsent(target, tile.slot());
            } else if (tile.role() == TileRole.HEADER && header == null) {
                header = tile;
            } else if (tile.role() == TileRole.ACTION && !destructive(tile)) {
                controls.add(tile);
            } else {
                rest.add(tile);
            }
        }
        syncMarks(controls, host);
        identity.setVisible(header != null);
        lore.setText(header == null ? "" : String.join("\n", nonBlank(header.shownDescription())));
        lore.setVisible(header != null && !LegacyText.isBlank(lore.text()));
        if (header != null) {
            identity.set(header);
        }
        syncBody(rest, host);
        List<String> labels = new ArrayList<>(view.breadcrumb());
        labels.add(LegacyText.strip(view.title()));
        setCrumbs(labels, (int index) -> {
            if (index < labels.size() - 1) {
                goBack();
            }
        });
        inputs.syncEditors();
    }

    private static List<String> nonBlank(List<String> lines) {
        List<String> kept = new ArrayList<>();
        for (String line : lines) {
            if (!LegacyText.isBlank(line)) {
                kept.add(line);
            }
        }
        return kept;
    }

    private static boolean destructive(PanelTile tile) {
        return tile.hint() != null && tile.hint().kind() == HintKind.DESTRUCTIVE;
    }

    private void syncMarks(List<PanelTile> controls, UiHost host) {
        Set<Integer> wanted = new HashSet<>();
        for (PanelTile tile : controls) {
            wanted.add(tile.slot());
        }
        marks.entrySet().removeIf((Map.Entry<Integer, PanelParts.ActionMark> entry) -> {
            boolean gone = !wanted.contains(entry.getKey());
            if (gone) {
                removeFromHeader(entry.getValue());
            }
            return gone;
        });
        for (PanelTile tile : controls) {
            PanelParts.ActionMark mark = marks.get(tile.slot());
            if (mark == null) {
                mark = addToHeader(new PanelParts.ActionMark(tile.slot(), markInput));
                marks.put(tile.slot(), mark);
            }
            mark.update(tile);
            mark.setTooltip(inputs.actionTooltip(tile, host));
        }
    }

    /** The body in reading order: tiles without a section first, then each section where it first appears. */
    private void syncBody(List<PanelTile> tiles, UiHost host) {
        body.clear();
        Set<Integer> entrySlots = new HashSet<>();
        Set<Integer> rowSlots = new HashSet<>();
        Set<String> headingIds = new HashSet<>();
        if (tiles.isEmpty() || tiles.size() == 1 && tiles.get(0).role() == TileRole.INFO) {
            if (tiles.isEmpty()) {
                empty.set(inputs.emptyText(host));
            } else {
                empty.set(tiles.get(0));
            }
            body.add(new Part(empty, false));
        } else {
            Map<String, List<PanelTile>> sections = new LinkedHashMap<>();
            sections.put("", new ArrayList<>());
            for (PanelTile tile : tiles) {
                sections.computeIfAbsent(tile.section(), (String key) -> new ArrayList<>()).add(tile);
            }
            for (Map.Entry<String, List<PanelTile>> section : sections.entrySet()) {
                if (!section.getKey().isEmpty()) {
                    body.add(new Part(heading("section:" + section.getKey(), section.getKey(), headingIds), true));
                }
                for (PanelTile tile : section.getValue()) {
                    body.add(part(tile, host, entrySlots, rowSlots, headingIds));
                }
            }
        }
        entries.keySet().retainAll(entrySlots);
        inputs.keepRows(rowSlots);
        headings.keySet().retainAll(headingIds);
    }

    private Part part(PanelTile tile, UiHost host, Set<Integer> entrySlots, Set<Integer> rowSlots, Set<String> headingIds) {
        if (tile.role() == TileRole.HEADER) {
            return new Part(heading("heading:" + tile.slot(), tile.name(), headingIds), true);
        }
        if (tile.role() == TileRole.ENTRY || tile.role() == TileRole.NAVIGATION) {
            PanelEntry entry = entries.computeIfAbsent(tile.slot(), (Integer slot) -> new PanelEntry(slot, inputs));
            PanelDress dress = view.dress();
            entry.update(tile, dress == null ? null : dress.progress(tile.slot()), host);
            entry.theme(tileTheming(), themeSkill());
            entrySlots.add(tile.slot());
            return new Part(entry, false);
        }
        rowSlots.add(tile.slot());
        return new Part(inputs.row(tile, false), false);
    }

    private SectionHeading heading(String id, String text, Set<String> used) {
        used.add(id);
        SectionHeading heading = headings.computeIfAbsent(id, (String key) -> new SectionHeading(key, text));
        heading.setText(LegacyText.strip(text));
        return heading;
    }

    @Override
    protected void compose(Flow flow, UiDraw metrics, int width) {
        boolean pin = header != null && flow.spread();
        if (pin) {
            flow.pinFirstPage();
        } else {
            flow.balance();
        }
        if (header != null) {
            flow.add(identity);
            if (lore.visible()) {
                flow.text(lore, metrics.lineHeight() * LORE_LINES);
            }
        }
        if (pin) {
            flow.nextPage();
        }
        for (Part part : body) {
            if (part.heading()) {
                flow.heading(part.node());
            } else {
                flow.add(part.node(), ROW_GAP);
            }
        }
    }

    @Override
    protected void layoutScreen(UiRect screen, UiDraw metrics) {
        super.layoutScreen(screen, metrics);
        if (toLast) {
            toLast = false;
            turnTo(leaves() - 1);
        }
        inputs.anchorEditors();
    }

    @Override
    protected boolean turnsOpen() {
        return true;
    }

    @Override
    protected boolean beyond(int direction) {
        return chromeSlots.containsKey(direction < 0 ? "previous" : "next");
    }

    @Override
    protected void turnBeyond(int direction) {
        Integer slot = chromeSlots.get(direction < 0 ? "previous" : "next");
        if (slot != null) {
            landing = direction;
            inputs.click(slot, ClickKind.LEFT);
        }
    }

    @Override
    protected String footLabel() {
        return inputs.pageText(view, chromeSlots, host());
    }

    @Override
    protected void goBack() {
        Integer slot = chromeSlots.get("back");
        if (slot != null) {
            inputs.click(slot, ClickKind.LEFT);
        } else {
            close();
        }
    }

    @Override
    public boolean keyPressed(UiKeyEvent event) {
        if (!editingText() && overlays().isEmpty()) {
            ClickKind kind = inputs.key(event.key(), event.modifiers());
            int target = slotUnder(hovered());
            if (target < 0) {
                target = slotUnder(focused());
            }
            if (kind != null && target >= 0) {
                inputs.click(target, kind);
                return true;
            }
            if (event.key() == UiKey.ESCAPE) {
                close();
                return true;
            }
        }
        return super.keyPressed(event);
    }

    private int slotUnder(UiNode node) {
        for (UiNode current = node; current != null; current = current.parent()) {
            if (current instanceof PanelEntry entry) {
                return entry.slot();
            }
            if (current instanceof PanelParts.ActionMark mark) {
                return mark.slot();
            }
        }
        return inputs.slotOf(node);
    }

    @Override
    protected void init() {
        super.init();
        refresh();
    }

    @Override
    public void removed() {
        super.removed();
        if (!silent) {
            silent = true;
            inputs.closed();
        }
    }

    private final class MarkInput implements PanelParts.MarkInput {
        @Override
        public void pressed(PanelParts.ActionMark mark, UiMouseEvent event) {
            ClickKind kind = inputs.press(mark.slot(), event);
            if (kind == null) {
                return;
            }
            if (kind == ClickKind.LEFT && inputs.edits(mark.data())) {
                inputs.openEditor(mark.slot(), mark.bounds(), mark.data());
                return;
            }
            services().playClick();
            inputs.click(mark.slot(), kind);
        }

        @Override
        public void released(PanelParts.ActionMark mark, UiMouseEvent event) {
            ClickKind kind = inputs.release(mark.slot(), event);
            if (kind != null && !inputs.edits(mark.data())) {
                inputs.click(mark.slot(), kind);
            }
        }

        @Override
        public void activated(PanelParts.ActionMark mark) {
            if (inputs.edits(mark.data())) {
                inputs.openEditor(mark.slot(), mark.bounds(), mark.data());
            } else {
                services().playClick();
                inputs.click(mark.slot(), ClickKind.LEFT);
            }
        }
    }
}
