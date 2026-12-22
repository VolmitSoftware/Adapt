package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class StasisScriptTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private StasisScript script;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillChronos.class));
    script = (StasisScript) bench.ability("enchanting", "chronos", AbilitySlot.FIRST, 3).getSignature();
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anyScriptedWeaponInHandTakesPriorityOverTheHotbar() {
    bench.player.holding(FakeItem.tool("iron_sword", 250).enchant("fire_aspect", 1));
    bench.player.inventory().setItem(2, FakeItem.tool("diamond_sword", 1400).enchant("sharpness", 5));
    assertThat(script.weapon(bench.player)).containsOnlyKeys(Id.minecraft("fire_aspect"));
  }

  @Test
  void theHighestApplicableWeaponInTheHotbarWins() {
    bench.player.holding(FakeItem.tool("iron_sword", 250).enchant("unbreaking", 3));
    bench.player.inventory().setItem(1, FakeItem.tool("iron_axe", 250).enchant("sharpness", 2));
    bench.player.inventory().setItem(7, FakeItem.tool("diamond_sword", 1400).enchant("smite", 4));
    bench.player.inventory().setItem(14, FakeItem.tool("netherite_sword", 1500).enchant("sharpness", 5));

    assertThat(script.weapon(bench.player)).containsEntry(Id.minecraft("smite"), 4);
  }

  @Test
  void theDamageRuneUsesTheTargetsSpecies() {
    FakeLiving undead = MutationKit.zombie(bench.world, 2D, 61D, 0D);
    undead.trait(EntityTrait.UNDEAD);
    FakeItem weapon = FakeItem.tool("iron_sword", 250).enchant("sharpness", 2)
        .enchant("smite", 4).enchant("bane_of_arthropods", 5);
    assertThat(StasisScript.damageLevel(weapon.enchantments(), undead)).isEqualTo(4);
    assertThat(StasisScript.damageLevel(weapon.enchantments(), null)).isEqualTo(5);
  }

  @Test
  void aBowAndAnUnenchantedSwordCannotScriptTheClock() {
    bench.player.holding(FakeItem.tool("bow", 120).enchant("power", 4));
    bench.player.inventory().setItem(8, FakeItem.tool("iron_sword", 250));
    assertThat(script.weapon(bench.player)).isNull();
  }
}
