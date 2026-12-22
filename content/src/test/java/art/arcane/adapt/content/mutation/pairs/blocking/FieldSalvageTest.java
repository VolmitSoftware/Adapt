package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.engine.component.ComponentSupport;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.engine.platform.EngineRecipeView;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.RecipeChoice;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Blocking leading Crafting, second ability: Field Salvage strips gear off a parried mob. */
class FieldSalvageTest {
  private static final Id BOW = Id.minecraft("bow");
  private static final Id STICK = Id.minecraft("stick");
  private static final Id STRING = Id.minecraft("string");

  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "crafting", SkillCrafting.class);
    shield.bench.platform.recipes().serverRecipe(new EngineRecipeView(BOW, RecipeView.Kind.SHAPED,
        List.of(" SX", "S X", " SX"), Map.of('S', RecipeChoice.ofTypes(List.of(STICK)), 'X', RecipeChoice.ofTypes(List.of(STRING))),
        List.of(), FakeItem.of("bow")));
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  private FakeLiving archer(float dropChance) {
    FakeLiving mob = shield.zombie(0.5D, 2.5D);
    mob.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.tool("bow", 384));
    mob.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, dropChance);
    return mob;
  }

  /** Parries the mob with the value table rating a bow above its sticks, as the real table does. */
  private void parry(FakeLiving mob) {
    try (MockedStatic<ComponentSupport> values = mockStatic(ComponentSupport.class, CALLS_REAL_METHODS)) {
      values.when(() -> ComponentSupport.getValue(any(Id.class))).thenAnswer((invocation) ->
          BOW.equals(invocation.getArgument(0)) ? 20D : 1D);
      shield.parry(mob);
    }
  }

  private int materials() {
    return shield.bench.count(STICK) + shield.bench.count(STRING);
  }

  @Test
  void aParryTearsTheSpawnedBowOffAndPaysItsMaterials() {
    shield.ability(AbilitySlot.SECOND, 3, FieldSalvage.class);
    FakeLiving mob = archer(0.085F);

    parry(mob);

    assertThat(mob.equipment(EquipmentSlot.MAIN_HAND).isEmpty()).isTrue();
    assertThat(materials()).isEqualTo(3);
  }

  @Test
  void theFirstLevelPaysAboutHalf() {
    shield.ability(AbilitySlot.SECOND, 1, FieldSalvage.class);
    int paid = 0;
    for (int i = 0; i < 20; i++) {
      parry(archer(0.085F));
    }
    paid = materials();

    assertThat(paid).isBetween(20, 40);
  }

  @Test
  void pickedUpGearDropsIntactAtTheMobsFeet() {
    shield.ability(AbilitySlot.SECOND, 3, FieldSalvage.class);
    FakeLiving mob = shield.zombie(0.5D, 2.5D);
    FakeItem sword = FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 4);
    mob.setEquipment(EquipmentSlot.MAIN_HAND, sword);
    mob.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, 2F);

    parry(mob);

    assertThat(mob.equipment(EquipmentSlot.MAIN_HAND).isEmpty()).isTrue();
    List<ItemRef> dropped = dropped();
    assertThat(dropped).hasSize(1);
    assertThat(dropped.get(0).type()).isEqualTo(Id.minecraft("diamond_sword"));
    assertThat(dropped.get(0).enchantments()).containsEntry(Id.minecraft("sharpness"), 4);
    assertThat(materials()).isZero();
  }

  @Test
  void aSpawnerMobLosesItsGearButPaysNothing() {
    shield.ability(AbilitySlot.SECOND, 3, FieldSalvage.class);
    FakeLiving mob = archer(0.085F);
    MobOrigin.record(mob, CreatureSpawnEvent.Reason.SPAWNER);

    parry(mob);

    assertThat(mob.equipment(EquipmentSlot.MAIN_HAND).isEmpty()).isTrue();
    assertThat(materials()).isZero();
    assertThat(dropped()).isEmpty();
  }

  @Test
  void aBossKeepsItsGear() {
    shield.ability(AbilitySlot.SECOND, 3, FieldSalvage.class);
    FakeLiving mob = archer(0.085F);
    mob.trait(EntityTrait.BOSS);

    parry(mob);

    assertThat(mob.equipment(EquipmentSlot.MAIN_HAND).type()).isEqualTo(BOW);
    assertThat(materials()).isZero();
  }

  @Test
  void anUntimedBlockStripsNothing() {
    shield.ability(AbilitySlot.SECOND, 3, FieldSalvage.class);
    FakeLiving mob = archer(0.085F);

    shield.blocked(mob, 6D);

    assertThat(mob.equipment(EquipmentSlot.MAIN_HAND).type()).isEqualTo(BOW);
  }

  @Test
  void theBestArmorGoesWhenTheMobHoldsNoWeapon() {
    shield.ability(AbilitySlot.SECOND, 3, FieldSalvage.class);
    FakeLiving mob = shield.zombie(0.5D, 2.5D);
    mob.setEquipment(EquipmentSlot.HEAD, FakeItem.of("leather_helmet").armor(EquipmentSlot.HEAD, 1D, 0D));
    mob.setEquipment(EquipmentSlot.CHEST, FakeItem.of("iron_chestplate").armor(EquipmentSlot.CHEST, 6D, 0D));
    mob.setEquipmentDropChance(EquipmentSlot.HEAD, 0.085F);
    mob.setEquipmentDropChance(EquipmentSlot.CHEST, 0.085F);

    parry(mob);

    assertThat(mob.equipment(EquipmentSlot.CHEST).isEmpty()).isTrue();
    assertThat(mob.equipment(EquipmentSlot.HEAD).isEmpty()).isFalse();
  }

  private List<ItemRef> dropped() {
    List<ItemRef> items = new ArrayList<>();
    for (EntityRef entity : shield.bench.world.entities()) {
      if (entity instanceof ItemEntityRef item && item.isValid()) {
        items.add(item.item());
      }
    }
    return items;
  }
}
