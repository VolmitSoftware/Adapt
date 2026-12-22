package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class FieldKilnTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillCrafting.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private FieldKiln learn(int level) {
    Ground.setUp(bench, "crafting", AbilitySlot.FIRST, level, Map.of());
    return level > 0 ? bench.handler("excavation", "crafting", AbilitySlot.FIRST, FieldKiln.class) : null;
  }

  private PlayerSwapHandItemsEvent press() {
    return bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player, bench.player.inventory().mainHand(),
        bench.player.inventory().offHand()));
  }

  private FieldKiln lit(int level) {
    FieldKiln kiln = learn(level);
    press();
    assertThat(kiln.lit(bench.player)).isTrue();
    return kiln;
  }

  private void fuel(String item, int amount) {
    bench.player.inventory().addItem(new FakeItem(Id.minecraft(item), amount));
  }

  private int found(String type) {
    return bench.count(Id.minecraft(type));
  }

  private void digRow(String type, int count) {
    for (int x = 0; x < count; x++) {
      Ground.dig(bench, x, 60, 3, type);
    }
  }

  @Test
  void theSpadeKeyLightsAndBanksTheKiln() {
    FieldKiln kiln = learn(1);

    PlayerSwapHandItemsEvent first = press();
    assertThat(first.isCancelled()).isTrue();
    assertThat(kiln.lit(bench.player)).isTrue();

    press();
    assertThat(kiln.lit(bench.player)).isFalse();
  }

  @Test
  void concretePowderSetsWithoutFuel() {
    lit(1);

    Ground.dig(bench, 0, 60, 3, "white_concrete_powder");
    Ground.dig(bench, 1, 60, 3, "lime_concrete_powder");

    assertThat(found("white_concrete")).isEqualTo(1);
    assertThat(found("lime_concrete")).isEqualTo(1);
    assertThat(found("white_concrete_powder")).isZero();
  }

  @Test
  void glassUsesFuelAtFurnaceRates() {
    lit(1);
    fuel("coal", 1);

    digRow("sand", 9);

    assertThat(found("glass")).isEqualTo(8);
    assertThat(found("sand")).isEqualTo(1);
    assertThat(found("coal")).isZero();
  }

  @Test
  void redSandFiresToGlassToo() {
    lit(1);
    fuel("charcoal", 1);

    Ground.dig(bench, 0, 60, 3, "red_sand");

    assertThat(found("glass")).isEqualTo(1);
    assertThat(found("charcoal")).isZero();
  }

  @Test
  void aBankedKilnKeepsSand() {
    FieldKiln kiln = lit(1);
    fuel("coal", 1);
    press();
    assertThat(kiln.lit(bench.player)).isFalse();

    digRow("sand", 3);

    assertThat(found("sand")).isEqualTo(3);
    assertThat(found("glass")).isZero();
    assertThat(found("coal")).isEqualTo(1);
  }

  @Test
  void noOutputWithoutFuel() {
    lit(1);

    digRow("sand", 3);

    assertThat(found("sand")).isEqualTo(3);
    assertThat(found("glass")).isZero();
  }

  @Test
  void clayFiresFromLevelTwo() {
    lit(1);
    fuel("coal", 1);
    Ground.dig(bench, 0, 60, 3, "clay");
    assertThat(found("brick")).isZero();
    assertThat(found("terracotta")).isZero();
    bench.player.holding(Ground.shovel());

    bench.close();
    start();
    lit(2);
    fuel("coal", 1);
    Ground.dig(bench, 0, 60, 3, "clay");

    assertThat(found("brick") + found("terracotta")).isPositive();
    assertThat(found("clay_ball")).isZero();
  }

  @Test
  void levelThreeFiresSixteenItemsPerCoal() {
    FieldKiln kiln = lit(3);
    fuel("coal", 1);

    digRow("sand", 16);

    assertThat(found("glass")).isEqualTo(16);
    assertThat(found("coal")).isZero();
    assertThat(kiln.lit(bench.player)).isTrue();
  }

  @Test
  void levelOneAndTwoFireEightPerCoal() {
    lit(2);
    fuel("coal", 2);

    digRow("sand", 9);

    assertThat(found("glass")).isEqualTo(9);
    assertThat(found("coal")).isEqualTo(0);
  }

  @Test
  void withoutTheAbilitySandStaysSand() {
    learn(0);
    fuel("coal", 1);

    digRow("sand", 2);

    assertThat(found("sand")).isEqualTo(2);
    assertThat(found("coal")).isEqualTo(1);
  }

  @Test
  void leavingKeepsTheKilnLitButDropsLeftoverHeat() {
    FieldKiln kiln = lit(1);
    fuel("coal", 2);
    digRow("sand", 1);

    bench.adapt.post(new PlayerQuitEvent(bench.player));

    assertThat(kiln.lit(bench.player)).isTrue();
    assertThat(found("coal")).isEqualTo(1);
  }
}
