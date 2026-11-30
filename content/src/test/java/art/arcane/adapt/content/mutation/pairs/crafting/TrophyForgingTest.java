package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.HunterTrophySkinner;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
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
import static org.assertj.core.api.Assertions.within;

/** Crafting leading Hunter, first ability: Trophy Forging makes weapons from trophies hit that species harder. */
class TrophyForgingTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillHunter.class, "hunter");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aTrophySwordHitsItsSpeciesTenPercentHarder() {
    craft.ability(AbilitySlot.FIRST, 1, TrophyForging.class);
    craft.learn("hunter", "hunter/trophy_skinner", 1, HunterTrophySkinner.class);

    assertThat(hitZombieWith(forge(trophy()))).isCloseTo(11D, within(1.0E-9D));
  }

  @Test
  void aSwordFromPlainMaterialsHitsAsUsual() {
    craft.ability(AbilitySlot.FIRST, 3, TrophyForging.class);
    craft.learn("hunter", "hunter/trophy_skinner", 1, HunterTrophySkinner.class);

    assertThat(hitZombieWith(forge(CraftingBench.item("iron_ingot")))).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void withoutTrophySkinnerDropsRememberNothing() {
    craft.ability(AbilitySlot.FIRST, 3, TrophyForging.class);

    assertThat(hitZombieWith(forge(trophy()))).isCloseTo(10D, within(1.0E-9D));
  }

  private ItemRef trophy() {
    EntityDeathEvent death = craft.bench.adapt.post(new EntityDeathEvent(MutationKit.zombie(craft.bench.world, 2D, 61D, 2D),
        craft.bench.player, craft.bench.player, craft.bench.player, DamageCause.ENTITY_ATTACK,
        List.of(CraftingBench.item("iron_ingot")), 0));
    return Drops.of(craft, death, Id.minecraft("iron_ingot"));
  }

  private ItemRef forge(ItemRef material) {
    return craft.prepare(FakeItem.tool("iron_sword", 250), Id.minecraft("iron_sword"), material, material,
        CraftingBench.item("stick")).result();
  }

  private double hitZombieWith(ItemRef sword) {
    craft.bench.player.holding(sword);
    FakeLiving zombie = MutationKit.zombie(craft.bench.world, 0.5D, 61D, 2D);
    return craft.bench.kit.hit(craft.bench.player, zombie, 10D, false).damage();
  }
}
