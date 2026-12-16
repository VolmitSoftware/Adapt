package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.engine.adaptation.PlayerStateRegistry;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Discovery, second ability: Sherd Mold copies a sherd for clay. */
class SherdMoldTest {
  private static final Id SHERD = Id.minecraft("angler_pottery_sherd");

  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillDiscovery.class, "discovery");
    craft.bench.player.inventory().setItem(10, CraftingBench.item("clay_ball", 9));
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aSherdAndFourClayMakeACopyAndKeepTheOriginal() {
    craft.ability(AbilitySlot.SECOND, 1, SherdMold.class);

    CraftItemEvent e = press();

    assertThat(e.isCancelled()).isFalse();
    assertThat(e.currentItem().type()).isEqualTo(SHERD);
    assertThat(craft.bench.count(SHERD)).isEqualTo(1);
    assertThat(craft.bench.count(Id.minecraft("clay_ball"))).isEqualTo(6);
  }

  @Test
  void theFirstLevelPressesOneCopyADay() {
    craft.ability(AbilitySlot.SECOND, 1, SherdMold.class);
    press();

    assertThat(press().isCancelled()).isTrue();
    assertThat(craft.bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("No copies left today"));
  }

  @Test
  void theDailyCopyOutlastsTheQuitSweep() {
    craft.ability(AbilitySlot.SECOND, 1, SherdMold.class);
    press();

    PlayerStateRegistry.clearPlayer(craft.bench.player.uuid());

    assertThat(press().isCancelled()).isTrue();
  }

  @Test
  void aCancelledPressKeepsTheClayAndTheDailyAllowance() {
    craft.ability(AbilitySlot.SECOND, 1, SherdMold.class);
    CraftItemEvent attempt = craft.craft(CraftingBench.item("brick"), SherdMold.RECIPE,
        CraftingBench.item("angler_pottery_sherd"), CraftingBench.item("clay_ball"));
    attempt.setCancelled(true);
    craft.bench.advance(1);

    assertThat(craft.bench.count(SHERD)).isZero();
    assertThat(craft.bench.count(Id.minecraft("clay_ball"))).isEqualTo(9);
    assertThat(press().isCancelled()).isFalse();
    assertThat(craft.bench.count(SHERD)).isOne();
  }

  @Test
  void tooLittleClayRefusesTheCopy() {
    craft.ability(AbilitySlot.SECOND, 1, SherdMold.class);
    craft.bench.player.inventory().setItem(10, CraftingBench.item("clay_ball", 2));

    assertThat(press().isCancelled()).isTrue();
    assertThat(craft.bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Needs 3 clay"));
  }

  private CraftItemEvent press() {
    return craft.complete(craft.craft(CraftingBench.item("brick"), SherdMold.RECIPE, CraftingBench.item("angler_pottery_sherd"),
        CraftingBench.item("clay_ball")));
  }
}
