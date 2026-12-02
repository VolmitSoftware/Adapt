package art.arcane.adapt.content.golem.plinth;

import art.arcane.adapt.content.golem.GolemRuneType;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class InfusionTintTest {
  @Test
  void everyAspectAndTheMasterworkHeartHaveTheirOwnTint() {
    Set<Rgb> colors = new HashSet<>();
    for (GolemRuneType aspect : GolemRuneType.values()) {
      InfusionTint tint = InfusionTint.of(aspect);
      assertThat(tint).as("%s", aspect).isNotNull();
      assertThat(tint.colors()).as("%s", aspect).hasSize(1);
      assertThat(colors.add(tint.color())).as("%s has a colour of its own", aspect).isTrue();
    }
    InfusionTint heart = InfusionTint.of(infusion("golemancy:masterwork_heart"));
    assertThat(heart.colors()).hasSize(InfusionVortex.ARMS);
    for (Rgb color : heart.colors()) {
      assertThat(colors.add(color)).as("prismatic heart colour %s", color).isTrue();
    }
  }

  @Test
  void eachAspectReadsAsItsElement() {
    assertThat(hue(GolemRuneType.SWIFTNESS)).as("pale cyan").matches(c -> c.blue() > 200 && c.green() > 200 && c.red() < c.green());
    assertThat(hue(GolemRuneType.MIGHT)).as("iron grey").matches(c -> spread(c) < 24 && c.red() > 120 && c.red() < 220);
    assertThat(hue(GolemRuneType.EMBER)).as("flame orange").matches(c -> c.red() > 200 && c.green() > c.blue() && c.green() < c.red());
    assertThat(hue(GolemRuneType.TIDE)).as("deep blue").matches(c -> c.blue() > 150 && c.red() < 80 && c.green() < c.blue());
    assertThat(hue(GolemRuneType.ORDER)).as("gold").matches(c -> c.red() > 200 && c.green() > 150 && c.blue() < 100);
    assertThat(hue(GolemRuneType.ENTROPY)).as("purple").matches(c -> c.red() > c.green() && c.blue() > c.green() && c.blue() > 150);
    assertThat(hue(GolemRuneType.BULWARK)).as("obsidian violet").matches(c -> c.blue() > c.green() && c.red() > c.green() && c.blue() < 140);
  }

  @Test
  void anInfusionTakesTheTintOfTheRuneItMakes() {
    for (GolemRuneType aspect : GolemRuneType.values()) {
      for (int tier = GolemRuneType.MIN_TIER; tier <= GolemRuneType.MAX_TIER; tier++) {
        assertThat(InfusionTint.of(infusion("golemancy:rune/" + aspect.id() + "/" + tier))).as("%s %d", aspect, tier).isSameAs(InfusionTint.of(aspect));
      }
    }
    assertThat(InfusionTint.of(infusion("golemancy:masterwork_heart"))).isNotIn(tints());
  }

  @Test
  void armsCycleThroughThePrismaticColours() {
    InfusionTint heart = InfusionTint.of(infusion("golemancy:masterwork_heart"));
    assertThat(heart.color(0)).isEqualTo(heart.color(InfusionVortex.ARMS));
    assertThat(heart.color(1)).isNotEqualTo(heart.color(0));
    assertThat(heart.color(-1)).isEqualTo(heart.color(InfusionVortex.ARMS - 1));
    InfusionTint tide = InfusionTint.of(GolemRuneType.TIDE);
    assertThat(tide.color(3)).isEqualTo(tide.color());
  }

  private static Rgb hue(GolemRuneType aspect) {
    return InfusionTint.of(aspect).color();
  }

  private static int spread(Rgb color) {
    int max = Math.max(color.red(), Math.max(color.green(), color.blue()));
    int min = Math.min(color.red(), Math.min(color.green(), color.blue()));
    return max - min;
  }

  private static List<InfusionTint> tints() {
    return List.of(InfusionTint.of(GolemRuneType.SWIFTNESS), InfusionTint.of(GolemRuneType.MIGHT), InfusionTint.of(GolemRuneType.EMBER),
        InfusionTint.of(GolemRuneType.TIDE), InfusionTint.of(GolemRuneType.ORDER), InfusionTint.of(GolemRuneType.ENTROPY),
        InfusionTint.of(GolemRuneType.BULWARK));
  }

  static Infusion infusion(String result) {
    return infusion(result, 100);
  }

  static Infusion infusion(String result, int durationTicks) {
    return new Infusion("test", Id.parse(result), () -> mock(ItemRef.class), item -> true, List.of(item -> true, item -> true,
        item -> true, item -> true), Id.parse("golemancy:blank_rune"), List.of(), 2, durationTicks, InfusionRecipe.RUNIC_AUGMENTS.toString(), 1);
  }
}
