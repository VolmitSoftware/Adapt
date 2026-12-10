package art.arcane.adapt.pack.menu;

import art.arcane.adapt.client.skin.SkinPlan;
import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.pack.PackResources;
import art.arcane.adapt.pack.layout.SkinArt;
import art.arcane.adapt.pack.surface.PackSlot;
import art.arcane.adapt.pack.surface.PackSurface;
import art.arcane.adapt.pack.surface.SlotLook;
import art.arcane.adapt.pack.surface.TitleRun;
import art.arcane.adapt.pack.text.Align;
import art.arcane.adapt.pack.text.RowFont;
import art.arcane.adapt.pack.text.TitleComposer;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.MenuButton;
import art.arcane.adapt.platform.menu.MenuSession;
import art.arcane.adapt.platform.menu.MenuSkin;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Dresses a skinned chest menu ({@link ChestMenu#skin()}) as a book page drawn from the same {@link SkinPlan} the client
 * mod draws: the plan's sprites, then its texts, as title glyphs over the real chest. Background fillers draw and say
 * nothing; slots the plan's ghosts cover draw nothing but keep their name and lore in the kit's tooltip frame, as every
 * other item shows. The
 * player inventory stays real and sits in the page's stores. Clicks and closing work as in the {@link LedgerSkin}.
 */
public final class SkinPage {
  private SkinPage() {
  }

  /** The skinned menu and its surface; clicks reach the original handlers with {@code exposed} as their session. */
  public static LedgerSkin.Skinned skin(ChestMenu menu, PackResources resources, MenuSession exposed, Consumer<MenuSession> closed) {
    MenuSkin skin = Objects.requireNonNull(menu.skin(), "skin");
    SkinPlan.Steps steps = SkinPlan.plan(skin, menu.rows(), menu.title(), SkinPlan.cells(menu), PageTone.LIGHT);
    TitleComposer title = compose(resources, skin, SkinPlan.Window.chest(menu.rows()), steps);
    String tooltipKit = PackResources.kit(skin.kit(), 0).kit();
    Set<Integer> hidden = new HashSet<>(steps.hidden());
    PackSurface.Builder surface = PackSurface.builder().topRowsOnly(true);
    ChestMenu.Builder skinned = menu.toBuilder().onClose((MenuSession session) -> closed.accept(exposed));
    for (Map.Entry<Integer, MenuButton> entry : menu.buttons().entrySet()) {
      int slot = entry.getKey();
      MenuButton bound = LedgerSkin.rebound(entry.getValue(), exposed);
      SlotLook look;
      if (LedgerSkin.decoration(entry.getValue())) {
        look = resources.blank();
        bound = LedgerSkin.carried(bound, resources);
      } else if (hidden.contains(slot)) {
        look = resources.invisible(tooltipKit);
        bound = LedgerSkin.carried(bound, resources);
      } else {
        look = resources.framed(tooltipKit);
        bound = LedgerSkin.inked(bound);
      }
      surface.look(PackSlot.top(slot), look);
      skinned.set(slot, bound);
    }
    return new LedgerSkin.Skinned(skinned.build(), surface.title(title.runs()).build());
  }

  /**
   * The page of {@code skin} over a real chest, dispenser or hopper window, or the header over a station window, titled {@code title} whose slots hold real items:
   * the title runs alone, as a storage window or block container is retitled with. Every cell is the skin's own, so no
   * item is hidden.
   */
  public static List<TitleRun> title(PackResources resources, MenuSkin skin, SkinPlan.Window window, String title) {
    return compose(resources, skin, window, SkinPlan.plan(skin, window, title, skin.cells(), PageTone.LIGHT)).runs();
  }

  /**
   * The plan's sprites, then its texts, as title glyphs in the kit's art, or the fallback kit's when the pack lacks it.
   * A window that centres its title gets runs as wide as the space between the title margins, so it starts where a
   * chest's does.
   */
  private static TitleComposer compose(PackResources resources, MenuSkin skin, SkinPlan.Window window, SkinPlan.Steps steps) {
    String kit = SkinArt.folder(skin.kit());
    if (!resources.hasPaint(SkinArt.probe(kit, window))) {
      kit = SkinPlan.FALLBACK_KIT;
    }
    // Inks stay light: the composer turns every run colour to the viewer's tone, and pre-tinted pieces pick their dark key.
    TitleComposer title = resources.composer();
    for (SkinPlan.Sprite sprite : steps.sprites()) {
      sprite(title, resources, kit, window, sprite);
    }
    for (SkinPlan.Text text : steps.texts()) {
      if (text.lines() > 1) {
        List<RowFont> lines = new ArrayList<>();
        for (int line = 0; line < text.lines(); line++) {
          lines.add(resources.manifest().row(text.y() + (line * SkinPlan.LINE_PITCH)));
        }
        title.lines(lines, text.text(), text.x(), text.width(), align(text.align()), text.colour(), false);
      } else {
        title.text(resources.manifest().row(text.y()), text.text(), text.x(), text.width(), align(text.align()), text.colour());
      }
    }
    if (window.centredTitle()) {
      title.moveTo(steps.width() - resources.manifest().titleX());
    }
    return title;
  }

  /** Draws one plan sprite from its baked glyphs; a piece the pack lacks draws nothing. */
  private static void sprite(TitleComposer title, PackResources resources, String kit, SkinPlan.Window window, SkinPlan.Sprite sprite) {
    String piece = sprite.piece();
    if (piece.equals(SkinPlan.PANEL)) {
      panel(title, resources, kit, sprite);
    } else if (piece.equals(SkinPlan.PAGE)) {
      resources.paint(title, SkinArt.page(kit, window), sprite.x());
    } else if (piece.equals(SkinPlan.RIM)) {
      MenuSkin.Tone tone = rimTone(sprite.tint());
      if (tone != null) {
        resources.paint(title, SkinArt.rim(kit, tone, sprite.y()), sprite.x());
      }
    } else if (piece.startsWith(SkinPlan.GHOST)) {
      resources.paint(title, SkinArt.ghost(piece.substring(SkinPlan.GHOST.length()), sprite.y()), sprite.x());
    } else {
      resources.paint(title, SkinArt.cell(kit, piece, sprite.y()), sprite.x());
    }
  }

  /** A panel as its left cap, a middle strip per cell past the first, and its right cap, tinted when its tone is not plain. */
  private static void panel(TitleComposer title, PackResources resources, String kit, SkinPlan.Sprite sprite) {
    int y = sprite.y();
    int height = sprite.height();
    int middles = (sprite.width() - (2 * SkinArt.PANEL_CAP)) / SkinPlan.CELL;
    int x = sprite.x();
    part(title, resources, SkinArt.panel(kit, SkinArt.LEFT, y, height), x, sprite.tint());
    x += SkinArt.PANEL_CAP;
    for (int middle = 0; middle < middles; middle++) {
      part(title, resources, SkinArt.panel(kit, SkinArt.MIDDLE, y, height), x, sprite.tint());
      x += SkinPlan.CELL;
    }
    part(title, resources, SkinArt.panel(kit, SkinArt.RIGHT, y, height), x, sprite.tint());
  }

  private static void part(TitleComposer title, PackResources resources, String key, int x, int tint) {
    if (tint == -1) {
      resources.paint(title, key, x);
    } else {
      resources.paint(title, key, x, tint);
    }
  }

  /** The tone whose light rim colour is {@code tint}, or null. */
  static MenuSkin.Tone rimTone(int tint) {
    for (MenuSkin.Tone tone : SkinArt.RIM_TONES) {
      if (SkinPlan.tint(tone, PageTone.LIGHT) == tint) {
        return tone;
      }
    }
    return null;
  }

  private static Align align(MenuSkin.Align align) {
    return switch (align) {
      case LEFT -> Align.LEFT;
      case CENTER -> Align.CENTRE;
      case RIGHT -> Align.RIGHT;
    };
  }
}
