package art.arcane.adapt.pack;

import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.pack.hud.HudCorner;
import art.arcane.adapt.pack.hud.HudGlyphs;
import art.arcane.adapt.pack.manifest.PackManifest;
import art.arcane.adapt.pack.manifest.PackManifestReader;
import art.arcane.adapt.pack.manifest.PackSprites;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The numbers and names a released jar draws with that no manifest carries: every pack baked later must keep them, so
 * none of them may ever change. A new glyph, model or carrier is added under a new value instead.
 */
class PackLiteralsTest {
  @Test
  void theHudFontKeepsItsCodepointsAndSizes() {
    assertThat(List.of(HudGlyphs.FONT, HudGlyphs.DARK_FONT)).containsExactly("adapt:hud", "adapt:hud_dark");
    assertThat(new int[]{HudGlyphs.SHIFT_BITS, HudGlyphs.NEGATIVE_BASE, HudGlyphs.POSITIVE_BASE}).containsExactly(18, 0xE000, 0xE020);
    assertThat(new int[]{HudGlyphs.WELL, HudGlyphs.WELL_SIZE, HudGlyphs.WELL_ASCENT, HudGlyphs.WELL_ADVANCE}).containsExactly(0xE040, 20, 17, 21);
    assertThat(new int[]{HudGlyphs.WIPE_STEPS, HudGlyphs.WIPE_BASE}).containsExactly(8, 0xE040);
    assertThat(new int[]{HudGlyphs.ICON_SIZE, HudGlyphs.ICON_ASCENT, HudGlyphs.GLYPH_ADVANCE}).containsExactly(16, 15, 17);
    assertThat(new int[]{HudGlyphs.XP_TRACK, HudGlyphs.XP_BAR_WIDTH, HudGlyphs.XP_BAR_HEIGHT, HudGlyphs.XP_BAR_ADVANCE, HudGlyphs.XP_FILL_STEPS,
        HudGlyphs.XP_FILL_BASE}).containsExactly(0xE049, 60, 4, 61, 30, 0xE050);
    assertThat(HudGlyphs.FALLBACK_ICON).isEqualTo(0xE06F);
    assertThat(new int[]{HudGlyphs.PLATE_LEFT, HudGlyphs.PLATE_RIGHT, HudGlyphs.PLATE_BASE, HudGlyphs.PLATE_POWERS, HudGlyphs.PLATE_HEIGHT,
        HudGlyphs.PLATE_ASCENT}).containsExactly(0xE070, 0xE071, 0xE072, 8, 12, 7);
    assertThat(new int[]{HudGlyphs.BAR_TRACK, HudGlyphs.BAR_WIDTH, HudGlyphs.BAR_HEIGHT, HudGlyphs.BAR_ASCENT, HudGlyphs.BAR_FILL_BASE})
        .containsExactly(0xE07A, 28, 2, 2, 0xE080);
    assertThat(new int[]{HudGlyphs.FIRST_ICON, HudGlyphs.SMALL_ICON_OFFSET, HudGlyphs.SMALL_ICON_SIZE, HudGlyphs.SMALL_ICON_ASCENT,
        HudGlyphs.SMALL_ICON_ADVANCE}).containsExactly(0xE100, 0x0800, 10, 7, 11);
  }

  @Test
  void theHudCornerKeepsTheEncodingTheShaderDecodes() {
    assertThat(new int[]{HudCorner.BAND, HudCorner.ROW, HudCorner.ROW_BIAS, HudCorner.MARGIN}).containsExactly(16_384, 1_024, 64, 4);
  }

  @Test
  void titlesCarriersAndIconSuffixesStayPut() {
    assertThat(new int[]{PackManifestReader.SCHEMA, PackManifestReader.TITLE_X, PackManifestReader.TITLE_Y, PackManifestReader.KIT_SHADOW})
        .containsExactly(2, 8, 6, 0);
    assertThat(PackManifestReader.TITLE_FONT).isEqualTo("minecraft:default");
    assertThat(PackManifest.CARRIER).isEqualTo(Id.minecraft("book"));
    assertThat(List.of(PackManifest.FALLBACK_KIT, PackManifest.DIM, PackManifest.DARK_ICON)).containsExactly("adapt:tome", "#dim", "#dark");
    assertThat(PackSprites.itemModel("adapt:textures/gui/skill/agility.png")).isEqualTo(Id.adapt("adapt_ui/gui/skill/agility"));
  }

  @Test
  void effectModelsKeepTheirNames() {
    List<String> models = new ArrayList<>();
    for (PackLook look : PackLook.values()) {
      models.add(look.modelName());
    }
    assertThat(models).contains("stasis_t2", "stasis_t4", "stasis_t8", "sand_t2", "sand_t4", "sand_t8", "blood_t2", "blood_t4",
        "blood_t8", "veil_t2", "veil_t4", "veil_t8", "ward_t2", "hour_cage", "rune_ring", "rune_ring_wide", "glyph_ring", "time_dial",
        "time_hand", "hour_dial", "hour_hand", "edge_ring", "wave_ring", "gate_ring", "blueprint_ring", "ember_ring", "foam_ring", "gust_ring",
        "shock_ring", "light_rise", "rune_hoop", "glyph_hoop", "gate_coil", "flame_hoop", "soul_hoop", "splash_hoop", "swirl_hoop", "hour_ribs",
        "star", "impact", "glyph", "rift_tear", "rift_crack", "fracture", "beam", "bolt", "tether", "streak", "strand", "rift_thread", "flame",
        "soul_flame", "ripple", "crack");
    assertThat(PackLook.FADES).isEqualTo(2);
    assertThat(List.of(PackLook.STAR.model(0), PackLook.STAR.model(1), PackLook.STAR.model(2)))
        .containsExactly(Id.adapt("fx/star"), Id.adapt("fx/star_f1"), Id.adapt("fx/star_f2"));
  }
}
