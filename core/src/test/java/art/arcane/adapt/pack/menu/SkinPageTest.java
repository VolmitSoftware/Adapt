package art.arcane.adapt.pack.menu;

import art.arcane.adapt.client.skin.SkinPlan;
import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.pack.PackResources;
import art.arcane.adapt.pack.PackSamples;
import art.arcane.adapt.pack.layout.PackLayoutReader;
import art.arcane.adapt.pack.layout.SkinArt;
import art.arcane.adapt.pack.manifest.PackKeys;
import art.arcane.adapt.pack.manifest.PackManifest;
import art.arcane.adapt.pack.surface.PackSlot;
import art.arcane.adapt.pack.surface.SlotLook;
import art.arcane.adapt.pack.surface.TitleRun;
import art.arcane.adapt.pack.text.PackFontMetrics;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuButton;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuHint;
import art.arcane.adapt.platform.menu.MenuIcon;
import art.arcane.adapt.platform.menu.MenuMeta;
import art.arcane.adapt.platform.menu.MenuRole;
import art.arcane.adapt.platform.menu.MenuSession;
import art.arcane.adapt.platform.menu.MenuSkin;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;

/** Skinned menus of every shape keep their slots, handlers and text, and draw every planned piece from a baked glyph. */
class SkinPageTest {
  private static final String FONT = "adapt:ui/paint";
  private static final String DARK_FONT = "adapt:ui/paint_dark";
  private static final List<String> GHOSTS = List.of("core", "rune", "lock");
  private static final int FIRST = 0xF000;
  private static final MenuIcon STONE = MenuIcon.of(Id.minecraft("stone"), "Stone", List.of("lore"));
  private final Map<Integer, String> keys = new HashMap<>();
  private final Map<Integer, Integer> advances = new HashMap<>();
  private final PackResources resources = baked();

  /** The sample resources with one light and one dark glyph for every golemancy skin piece. */
  private PackResources baked() {
    PackManifest sample = PackSamples.manifest();
    Map<String, PackManifest.PaintArt> paint = new TreeMap<>(sample.paint());
    int codepoint = FIRST;
    for (SkinArt.Piece piece : SkinArt.pieces("golemancy", GHOSTS)) {
      String glyph = Character.toString(codepoint);
      paint.put(piece.key(), new PackManifest.PaintArt(FONT, glyph, 0, piece.width() + 1));
      paint.put(PackKeys.dark(piece.key()), new PackManifest.PaintArt(DARK_FONT, glyph, 0, piece.width() + 1));
      keys.put(codepoint, piece.key());
      advances.put(codepoint, piece.width() + 1);
      codepoint++;
    }
    PackManifest manifest = new PackManifest(sample.format(), sample.title(), sample.titleX(), sample.shift(), sample.rows(), sample.pages(),
        sample.hostSlots(), sample.items(), sample.tooltips(), paint, sample.hudGlyphs(), sample.toastModels(), sample.condensed(), sample.layout());
    return new PackResources(manifest, PackLayoutReader.builtIn(), PackFontMetrics.vanilla());
  }

  @Test
  void everySkinnedMenuKeepsItsButtonsAndDrawsEveryPlannedPiece() {
    Random random = new Random(11L);
    for (int round = 0; round < 200; round++) {
      int rows = 1 + random.nextInt(6);
      List<Integer> fired = new ArrayList<>();
      ChestMenu.Builder builder = ChestMenu.builder("Golem " + round, rows);
      MenuSkin.Builder skin = MenuSkin.builder("test:golem", random.nextBoolean() ? "golemancy" : "adapt:golemancy");
      for (int slot = 0; slot < rows * 9; slot++) {
        int index = slot;
        int kind = random.nextInt(4);
        if (kind == 1) {
          builder.set(slot, new MenuButton(STONE, (MenuClick click) -> fired.add(index)).withHint(MenuHint.navigation("next")));
        } else if (kind == 2) {
          builder.set(slot, MenuButton.display(STONE));
        }
        if (random.nextInt(3) == 0) {
          MenuSkin.Role role = MenuSkin.Role.values()[random.nextInt(MenuSkin.Role.values().length)];
          MenuSkin.Tone tone = MenuSkin.Tone.values()[random.nextInt(MenuSkin.Tone.values().length)];
          skin.cell(slot, new MenuSkin.Cell(role, tone, random.nextBoolean() ? GHOSTS.get(random.nextInt(GHOSTS.size())) : ""));
        }
      }
      int panelRow = random.nextInt(rows);
      int panelColumn = random.nextInt(9);
      skin.panel(new MenuSkin.Panel(panelColumn, panelRow, 1 + random.nextInt(9 - panelColumn), 1 + random.nextInt(rows - panelRow),
          "Heading", random.nextBoolean() ? MenuSkin.Tone.PLAIN : MenuSkin.Tone.ACTIVE));
      skin.label(0, random.nextInt(rows), 4, "Label", MenuSkin.Tone.WARNING, MenuSkin.Align.RIGHT);
      ChestMenu menu = builder.skin(skin.build()).build();

      LedgerSkin.Skinned skinned = SkinPage.skin(menu, resources, null, (MenuSession session) -> { });

      assertThat(skinned.menu().buttons().keySet()).isEqualTo(menu.buttons().keySet());
      assertThat(skinned.surface().topRowsOnly()).isTrue();
      assertThat(skinned.surface().lower()).isEmpty();
      for (Map.Entry<Integer, MenuButton> entry : menu.buttons().entrySet()) {
        MenuButton shown = skinned.menu().button(entry.getKey());
        assertThat(shown.icon().name()).isEqualTo(entry.getValue().icon().name());
        assertThat(shown.icon().lore()).isEqualTo(entry.getValue().icon().lore());
        assertThat(shown.hint()).isSameAs(entry.getValue().hint());
        assertThat(skinned.surface().look(PackSlot.top(entry.getKey()))).isNotNull();
        if (shown.clickable()) {
          shown.action().click(new MenuClick(null, null, entry.getKey(), ClickKind.LEFT));
        }
      }
      assertThat(fired).hasSize((int) menu.buttons().values().stream().filter(MenuButton::clickable).count());
      SkinPlan.Steps steps = SkinPlan.plan(menu.skin(), rows, menu.title(), SkinPlan.cells(menu), PageTone.LIGHT);
      assertThat(glyphs(skinned.surface().title(), FONT)).hasSize(expected(steps));
    }
  }

  @Test
  void aStorageTitleDrawsEveryPlannedPieceOfEveryRowCountAndItsTitle() {
    for (int rows = 2; rows <= 6; rows++) {
      MenuSkin skin = MenuSkin.storage("test:bag", "golemancy", rows);

      List<TitleRun> title = SkinPage.title(resources, skin, SkinPlan.Window.chest(rows), "Large Chest");

      SkinPlan.Steps steps = SkinPlan.plan(skin, rows, "Large Chest", skin.cells(), PageTone.LIGHT);
      assertThat(glyphs(title, FONT)).hasSize(expected(steps)).startsWith(SkinArt.page("golemancy", rows));
      assertThat(String.join("", title.stream().map(TitleRun::text).toList())).contains("Large Chest");
    }
  }

  @Test
  void aDispenserTitleDrawsEveryPlannedPieceAndEndsWhereItsCentringStartsItAtTheChestOrigin() {
    MenuSkin skin = MenuSkin.dispenserStorage("test:bag", "golemancy");

    List<TitleRun> title = SkinPage.title(resources, skin, SkinPlan.Window.DISPENSER, "Backpack");

    SkinPlan.Steps steps = SkinPlan.plan(skin, SkinPlan.Window.DISPENSER, "Backpack", skin.cells(), PageTone.LIGHT);
    assertThat(glyphs(title, FONT)).hasSize(expected(steps)).startsWith(SkinArt.page("golemancy", SkinPlan.Window.DISPENSER))
        .contains(SkinArt.cell("golemancy", SkinPlan.STORE, 16), SkinArt.cell("golemancy", SkinPlan.STORE, 141));
    assertThat(String.join("", title.stream().map(TitleRun::text).toList())).contains("Backpack");
    int width = advance(title);
    assertThat((steps.width() - width) / 2).isEqualTo(resources.manifest().titleX());
  }

  @Test
  void everyDispenserPieceIsBakedUnderItsOwnKeysBesideTheChestOnes() {
    List<String> pieces = SkinArt.pieces("crafting", GHOSTS).stream().map(SkinArt.Piece::key).toList();

    assertThat(pieces).doesNotHaveDuplicates().contains(SkinArt.page("crafting", SkinPlan.Window.DISPENSER),
        SkinArt.page("crafting", 3), SkinArt.panel("crafting", SkinArt.MIDDLE, 14, 58), SkinArt.cell("crafting", SkinPlan.STORE, 52),
        SkinArt.cell("crafting", SkinPlan.STORE, 83), SkinArt.cell("crafting", SkinPlan.WELL, 34), SkinArt.ghost("core", 17));
  }

  @Test
  void hopperPagesAndStationHeadersAreBakedForEveryKit() {
    List<String> pieces = SkinArt.pieces("crafting", GHOSTS).stream().map(SkinArt.Piece::key).toList();

    assertThat(pieces).doesNotHaveDuplicates().contains(SkinArt.page("crafting", SkinPlan.Window.HOPPER),
        SkinArt.probe("crafting", SkinPlan.Window.STATION),
        SkinArt.panel("crafting", SkinArt.MIDDLE, -SkinPlan.HEADER_HEIGHT, SkinPlan.HEADER_HEIGHT),
        SkinArt.panel("crafting", SkinArt.RIGHT, -SkinPlan.HEADER_HEIGHT, SkinPlan.HEADER_HEIGHT),
        SkinArt.cell("crafting", SkinPlan.STORE, 19), SkinArt.cell("crafting", SkinPlan.STORE, 50));
    assertThat(SkinArt.page("crafting", SkinPlan.Window.HOPPER)).endsWith("page_5x1");
  }

  @Test
  void aStationTitleIsTheKitHeaderThenItsTitle() {
    List<TitleRun> title = SkinPage.title(resources, SkinPlan.Window.STATION.skin("test:pocket", "golemancy"), SkinPlan.Window.STATION,
        "Pocket Stand");

    assertThat(glyphs(title, FONT)).startsWith(SkinArt.panel("golemancy", SkinArt.LEFT, -SkinPlan.HEADER_HEIGHT, SkinPlan.HEADER_HEIGHT));
  }

  @Test
  void aStorageTitleInAKitThePackLacksFallsBackToTheGolemancyArt() {
    List<TitleRun> title = SkinPage.title(resources, MenuSkin.storage("test:remote", "rift", 3), SkinPlan.Window.chest(3), "Chest");

    assertThat(glyphs(title, FONT)).startsWith(SkinArt.page("golemancy", 3));
  }

  @Test
  void spritesComeFirstFromThePageThenTheText() {
    ChestMenu menu = golem(MenuSkin.builder("test:golem", "golemancy").label(1, 0, 3, "Working", MenuSkin.Tone.ACTIVE, MenuSkin.Align.LEFT)
        .cell(0, new MenuSkin.Cell(MenuSkin.Role.SOCKET, MenuSkin.Tone.WARNING, "core")).build());

    List<TitleRun> title = SkinPage.skin(menu, resources, null, (MenuSession session) -> { }).surface().title();

    List<String> drawn = glyphs(title, FONT);
    assertThat(drawn.get(0)).isEqualTo(SkinArt.page("golemancy", 2));
    assertThat(drawn).contains(SkinArt.cell("golemancy", SkinPlan.WELL, 17), SkinArt.rim("golemancy", MenuSkin.Tone.WARNING, 17),
        SkinArt.ghost("core", 18));
    int lastPaint = 0;
    int firstText = -1;
    for (int index = 0; index < title.size(); index++) {
      if (title.get(index).font().equals(FONT)) {
        lastPaint = index;
      } else if (firstText < 0 && title.get(index).text().contains("Golem")) {
        firstText = index;
      }
    }
    assertThat(firstText).isGreaterThan(lastPaint);
  }

  @Test
  void aLongLabelWrapsOntoTheFreeRowBelowIt() {
    String question = "Release Brick the iron golem? Its cores and runes drop where it stands";
    ChestMenu menu = ChestMenu.builder("Confirm", 3)
        .set(19, new MenuButton(STONE, (MenuClick click) -> { }))
        .skin(MenuSkin.builder("test:confirm", "golemancy").label(0, 0, 9, question, MenuSkin.Tone.PLAIN, MenuSkin.Align.CENTER).build())
        .build();

    List<TitleRun> title = SkinPage.skin(menu, resources, null, (MenuSession session) -> { }).surface().title();

    List<String> lines = new ArrayList<>();
    for (int line = 0; line < 3; line++) {
      String font = resources.manifest().row(SkinPlan.textY(0) + (line * SkinPlan.LINE_PITCH)).font();
      StringBuilder text = new StringBuilder();
      title.stream().filter((TitleRun run) -> run.font().equals(font)).forEach((TitleRun run) -> text.append(run.text()));
      lines.add(text.toString().replaceAll("[^A-Za-z?]+", " ").trim());
    }
    assertThat(String.join(" ", lines)).isEqualTo(question);
    assertThat(lines).allSatisfy((String line) -> assertThat(line).isNotEmpty());
  }

  @Test
  void darkViewersGetTheDarkPieces() {
    ChestMenu menu = golem(MenuSkin.builder("test:golem", "golemancy").cell(0, MenuSkin.Cell.of(MenuSkin.Role.STORE)).build());

    List<TitleRun> title = PageTone.call(PageTone.DARK, () -> SkinPage.skin(menu, resources, null, (MenuSession session) -> { }).surface().title());

    assertThat(glyphs(title, DARK_FONT)).contains(SkinArt.page("golemancy", 2), SkinArt.cell("golemancy", SkinPlan.STORE, 17));
    assertThat(glyphs(title, FONT)).isEmpty();
  }

  @Test
  void ghostedSlotsKeepTheirTextAndFillersSayNothing() {
    MenuIcon pane = MenuIcon.of(Id.minecraft("gray_stained_glass_pane"), " ", List.of());
    ChestMenu menu = ChestMenu.builder("Golem", 1)
        .set(0, MenuButton.display(STONE))
        .set(1, MenuButton.display(pane).withMeta(MenuMeta.role(MenuRole.DECORATION)))
        .set(2, MenuButton.display(STONE))
        .skin(MenuSkin.builder("test:golem", "golemancy").cell(0, new MenuSkin.Cell(MenuSkin.Role.SOCKET, MenuSkin.Tone.PLAIN, "core")).build())
        .build();

    LedgerSkin.Skinned skinned = SkinPage.skin(menu, resources, null, (MenuSession session) -> { });

    SlotLook ghosted = skinned.surface().look(PackSlot.top(0));
    assertThat(ghosted.itemModel()).isEqualTo(resources.blank().itemModel());
    assertThat(ghosted.hideTooltip()).isFalse();
    assertThat(skinned.menu().button(0).icon().name()).isEqualTo("Stone");
    assertThat(skinned.menu().button(0).icon().lore()).containsExactly("lore");
    assertThat(skinned.surface().look(PackSlot.top(1)).hideTooltip()).isTrue();
    assertThat(skinned.surface().look(PackSlot.top(2)).itemModel()).isNull();
  }

  @Test
  void aKitWithoutArtBorrowsTheFallbackKit() {
    ChestMenu menu = golem(MenuSkin.builder("test:golem", "adapt:unknown").build());

    List<TitleRun> title = SkinPage.skin(menu, resources, null, (MenuSession session) -> { }).surface().title();

    assertThat(glyphs(title, FONT).get(0)).isEqualTo(SkinArt.page(SkinPlan.FALLBACK_KIT, 2));
  }

  @Test
  void everyTintedCellTonePicksItsBakedRim() {
    for (MenuSkin.Tone tone : MenuSkin.Tone.values()) {
      MenuSkin.Tone rim = SkinPage.rimTone(SkinPlan.tint(tone, PageTone.LIGHT));
      assertThat(rim).isEqualTo(tone == MenuSkin.Tone.PLAIN ? null : tone);
    }
  }

  private static ChestMenu golem(MenuSkin skin) {
    return ChestMenu.builder("Golem", 2).set(0, MenuButton.display(STONE)).skin(skin).build();
  }

  /** The piece keys of the glyphs of {@code font} in {@code title}, in drawing order. */
  private List<String> glyphs(List<TitleRun> title, String font) {
    List<String> drawn = new ArrayList<>();
    for (TitleRun run : title) {
      if (run.font().equals(font)) {
        run.text().codePoints().filter(keys::containsKey).forEach((int codepoint) -> drawn.add(keys.get(codepoint)));
      }
    }
    return drawn;
  }

  /** The title's width as the client measures it: shifts, baked glyphs and text runs added up. */
  private int advance(List<TitleRun> title) {
    Map<String, Integer> shifts = new HashMap<>();
    resources.manifest().shift().glyphs().forEach((Integer distance, String glyph) -> shifts.put(glyph, distance));
    int width = 0;
    for (TitleRun run : title) {
      if (run.font().equals(resources.manifest().shift().font())) {
        width += run.text().codePoints().map((int codepoint) -> shifts.get(Character.toString(codepoint))).sum();
      } else if (run.font().equals(FONT) || run.font().equals(DARK_FONT)) {
        width += run.text().codePoints().map(advances::get).sum();
      } else {
        width += PackFontMetrics.vanilla().width(run.text());
      }
    }
    return width;
  }

  /** How many glyphs {@code steps} take: a panel its two caps and a strip per cell past the first, any other sprite one. */
  private static int expected(SkinPlan.Steps steps) {
    int count = 0;
    for (SkinPlan.Sprite sprite : steps.sprites()) {
      count += sprite.piece().equals(SkinPlan.PANEL) ? 2 + ((sprite.width() - (2 * SkinArt.PANEL_CAP)) / SkinPlan.CELL) : 1;
    }
    return count;
  }
}
