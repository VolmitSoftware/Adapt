package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.platform.EngineRecipeView;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.recipe.RecipeChoice;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Crafting, first ability: Strip the Fallen breaks an armored kill's armor down. */
class StripTheFallenTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillCrafting.class));
    Kills.sword(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private static final Id IRON_INGOT = Id.minecraft("iron_ingot");

  @Test
  void aKillOnAnArmoredMobBreaksAPieceIntoIngots() {
    learn(1);
    FakeLiving zombie = Kills.zombie(bench, 2.5D, 0.5D);
    zombie.setEquipment(EquipmentSlot.CHEST, FakeItem.tool("iron_chestplate", 240));

    Kills.kill(bench, zombie);

    assertThat(bench.count(IRON_INGOT)).isEqualTo(4);
    assertThat(zombie.equipment(EquipmentSlot.CHEST).isEmpty()).isTrue();
  }

  @Test
  void aDropCollectorCannotAlsoKeepTheSalvagedChestplate() {
    learn(1);
    FakeLiving zombie = Kills.zombie(bench, 2.5D, 0.5D);
    FakeItem armor = FakeItem.tool("iron_chestplate", 240);
    zombie.setEquipment(EquipmentSlot.CHEST, armor);
    bench.adapt.bus().register(this, EntityDeathEvent.class, EventPriority.HIGHEST, event -> {
      event.drops().forEach(item -> bench.player.inventory().addItem(item));
      event.drops().clear();
    });
    bench.adapt.post(new EntityDeathEvent(zombie, bench.player, bench.player, bench.player,
        DamageCause.ENTITY_ATTACK, List.of(armor.copy()), 0));

    assertThat(bench.count(IRON_INGOT)).isEqualTo(4);
    assertThat(bench.count(armor.type())).isZero();
  }

  @Test
  void aCancelledDeathLeavesTheArmorInPlace() {
    learn(1);
    FakeLiving zombie = Kills.zombie(bench, 2.5D, 0.5D);
    FakeItem armor = FakeItem.tool("iron_chestplate", 240);
    zombie.setEquipment(EquipmentSlot.CHEST, armor);
    EntityDeathEvent death = new EntityDeathEvent(zombie, bench.player, bench.player, bench.player,
        DamageCause.ENTITY_ATTACK, List.of(armor.copy()), 0);
    death.setPlatformCancelled(true);

    bench.adapt.post(death);

    assertThat(bench.count(IRON_INGOT)).isZero();
    assertThat(zombie.equipment(EquipmentSlot.CHEST).type()).isEqualTo(armor.type());
    assertThat(death.drops()).hasSize(1);
  }

  @Test
  void aSummonedMobsBoundArmorIsNotSalvage() {
    learn(1);
    FakeLiving zombie = Kills.zombie(bench, 2.5D, 0.5D);
    zombie.setEquipment(EquipmentSlot.CHEST, FakeItem.tool("iron_chestplate", 240));
    zombie.setEquipmentDropChance(EquipmentSlot.CHEST, 0F);

    Kills.kill(bench, zombie);

    assertThat(bench.count(IRON_INGOT)).isZero();
  }

  @Test
  void anUnarmoredKillGivesNothing() {
    learn(3);

    Kills.kill(bench, Kills.zombie(bench, 2.5D, 0.5D));

    assertThat(bench.count(IRON_INGOT)).isZero();
  }

  @Test
  void withoutTheAbilityTheArmorStays() {
    bench.kit.mutate("swords", "crafting");
    FakeLiving zombie = Kills.zombie(bench, 2.5D, 0.5D);
    zombie.setEquipment(EquipmentSlot.CHEST, FakeItem.tool("iron_chestplate", 240));

    Kills.kill(bench, zombie);

    assertThat(bench.count(IRON_INGOT)).isZero();
  }

  private void learn(int level) {
    bench.platform.recipes().serverRecipe(new EngineRecipeView(Id.minecraft("iron_chestplate"), RecipeView.Kind.SHAPED,
        List.of("I I", "III", "III"), Map.of('I', RecipeChoice.ofTypes(List.of(IRON_INGOT))), List.of(),
        FakeItem.tool("iron_chestplate", 240)));
    bench.ability("swords", "crafting", AbilitySlot.FIRST, level);
    StripTheFallen ability = bench.handler("swords", "crafting", AbilitySlot.FIRST, StripTheFallen.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
  }
}
