package art.arcane.adapt.pack.bake;

import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.client.theme.SkillInk;
import art.arcane.adapt.client.theme.ThemeKit;
import art.arcane.adapt.client.theme.ToneRule;
import art.arcane.adapt.client.ui.kit.UiContrast;
import art.arcane.adapt.client.ui.kit.UiRamp;
import art.arcane.adapt.client.ui.kit.UiTheme;
import art.arcane.adapt.engine.asset.ThemeAssets;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Every kit, the built-in ones and those generated for addon skills, read on both papers: text in the book's inks and in
 * the kit's own accent reaches 4.5:1 on every paper it sits on (the sheets and the kit's page wash), and the state marks
 * (learned, refused, locked, chosen) reach 3:1.
 */
class DarkPaletteTest {
    private static final int[] CHAT = {0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA, 0x555555, 0x5555FF,
            0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF};

    @Test
    void textAndStateMarksReadOnEveryPaperOfEveryKitInBothTones() {
        List<String> problems = new ArrayList<>();
        for (PageTone tone : PageTone.values()) {
            try (PageTone.Scope ignored = PageTone.open(tone)) {
                List<Integer> sheets = List.of(UiRamp.page(0), UiRamp.page(1), UiRamp.page(2), UiRamp.page(3));
                for (ThemeAssets assets : Builtin.withGenerated()) {
                    ThemeKit kit = ThemeKit.parse(assets.skill().namespace(), new String(assets.kitJson(), StandardCharsets.UTF_8));
                    List<Integer> papers = new ArrayList<>(sheets);
                    papers.add(kit.wash());
                    String name = tone + " " + kit.id();
                    for (int paper : papers) {
                        need(problems, name + " text", UiRamp.ink(0), paper, UiContrast.TEXT);
                        need(problems, name + " muted text", UiRamp.ink(1), paper, UiContrast.TEXT);
                        need(problems, name + " accent ink", ToneRule.toned(0xFF000000 | SkillInk.of(kit.color('p'))), paper, UiContrast.TEXT);
                        need(problems, name + " learned", UiRamp.moss(0), paper, UiContrast.GRAPHIC);
                        need(problems, name + " refused", UiRamp.wine(2), paper, UiContrast.GRAPHIC);
                        need(problems, name + " locked", UiRamp.gold(0), paper, UiContrast.GRAPHIC);
                        need(problems, name + " chosen", UiRamp.blue(0), paper, UiContrast.GRAPHIC);
                    }
                }
                for (int colour : CHAT) {
                    for (int paper : sheets) {
                        need(problems, tone + " chat " + Integer.toHexString(colour), ToneRule.toned(0xFF000000 | SkillInk.of(colour)), paper,
                                UiContrast.TEXT);
                    }
                }
                UiTheme theme = UiTheme.current();
                for (int code = 0; code < theme.legacyColours().length; code++) {
                    need(problems, tone + " legacy " + code, theme.legacyColours()[code], theme.surface(), UiContrast.TEXT);
                }
            }
        }
        assertEquals(List.of(), problems);
    }

    @Test
    void darkPaperIsTheLightPaperMirroredAndEveryKitWashTurnsDark() {
        for (ThemeAssets assets : Builtin.withGenerated()) {
            ThemeKit kit = ThemeKit.parse(assets.skill().namespace(), new String(assets.kitJson(), StandardCharsets.UTF_8));
            int light = kit.wash();
            int dark = PageTone.call(PageTone.DARK, kit::wash);
            assertTrue(UiContrast.luminance(dark) < 0.12 && UiContrast.luminance(dark) < UiContrast.luminance(light), kit.id().toString());
            assertEquals(kit.color('k'), PageTone.call(PageTone.DARK, () -> kit.color('k')), kit.id().toString());
        }
        assertEquals(ToneRule.dark(UiRamp.PAGE[1]), PageTone.call(PageTone.DARK, () -> UiRamp.page(1)));
        assertEquals(UiRamp.LEATHER[2], PageTone.call(PageTone.DARK, () -> UiRamp.leather(2)));
    }

    private static void need(List<String> problems, String what, int ink, int paper, double minimum) {
        double ratio = UiContrast.ratio(ink | 0xFF000000, paper | 0xFF000000);
        if (ratio < minimum) {
            problems.add(String.format("%s %06X on %06X is %.2f", what, ink & 0xFFFFFF, paper & 0xFFFFFF, ratio));
        }
    }
}
