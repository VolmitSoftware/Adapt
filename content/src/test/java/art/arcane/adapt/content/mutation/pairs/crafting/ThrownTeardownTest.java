package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Axes, third ability: Thrown Teardown salvages drops where a thrown axe lands. */
class ThrownTeardownTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillAxes.class, "axes");
    SalvageRecipes.add(craft.bench.platform);
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aLandingAxeTakesOneDropApartAtTheFirstLevel() {
    craft.ability(AbilitySlot.THIRD, 1, ThrownTeardown.class);
    craft.dropAhead(CraftingBench.item("iron_block"));
    craft.dropAhead(CraftingBench.item("iron_block"));

    land("iron_axe");

    assertThat(craft.bench.count(Id.minecraft("iron_block"))).isEqualTo(1);
    assertThat(craft.bench.count(Id.minecraft("iron_ingot"))).isEqualTo(4);
  }

  @Test
  void theTopLevelTakesApartMoreAndGivesBackMore() {
    craft.ability(AbilitySlot.THIRD, 3, ThrownTeardown.class);
    craft.dropAhead(CraftingBench.item("iron_block"));
    craft.dropAhead(CraftingBench.item("iron_block"));

    land("iron_axe");

    assertThat(craft.bench.count(Id.minecraft("iron_block"))).isZero();
    assertThat(craft.bench.count(Id.minecraft("iron_ingot"))).isEqualTo(12);
  }

  @Test
  void aSnowballThatIsNotAnAxeLeavesDropsAlone() {
    craft.ability(AbilitySlot.THIRD, 3, ThrownTeardown.class);
    craft.dropAhead(CraftingBench.item("iron_block"));

    land("snowball");

    assertThat(craft.bench.count(Id.minecraft("iron_block"))).isEqualTo(1);
  }

  private void land(String thrown) {
    FakeProjectile axe = new FakeProjectile(Id.minecraft("snowball"), new Loc(craft.bench.world, 0.5D, 61D, 3.5D));
    axe.setItem(FakeItem.of(thrown));
    axe.setShooter(craft.bench.player);
    craft.bench.adapt.post(new ProjectileHitEvent(axe, null, null, null));
  }
}
