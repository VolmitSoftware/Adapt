package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.upgraded.Unmaker;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.engine.platform.EngineRecipeView;
import art.arcane.adapt.engine.value.MaterialCount;
import art.arcane.adapt.engine.value.MaterialRecipe;
import art.arcane.adapt.engine.value.MaterialValue;
import art.arcane.adapt.engine.value.MaterialValuePort;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.RecipeChoice;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Kinetics leading Crafting, first ability: Scrap Smash strips mob armor and breaks it into materials. */
class ScrapSmashTest {
  private static final Id CHESTPLATE = Id.minecraft("iron_chestplate");
  private static final Id HELMET = Id.minecraft("iron_helmet");
  private static final Id LEGGINGS = Id.minecraft("iron_leggings");
  private static final Id BOOTS = Id.minecraft("iron_boots");
  private static final Id INGOT = Id.minecraft("iron_ingot");

  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    AdaptPorts.install(MaterialValuePort.class, new IronValues());
    MaterialValue.invalidateCache();
    k = new KineticsBench(data, "crafting", SkillCrafting.class);
    k.bench.platform.recipes().serverRecipe(new EngineRecipeView(CHESTPLATE, RecipeView.Kind.SHAPED,
        List.of("I I", "III", "III"), Map.of('I', RecipeChoice.ofTypes(List.of(INGOT))), List.of(), FakeItem.of("iron_chestplate")));
    k.holdMace();
  }

  @AfterEach
  void stop() {
    k.close();
    AdaptPorts.uninstall(MaterialValuePort.class);
    MaterialValue.invalidateCache();
  }

  @Test
  void aSmashStripsOnePieceFromEveryArmoredMobInReachAndDropsItsMaterials() {
    learn(1);
    FakeLiving first = armored(1.5D, 0.5D, CHESTPLATE);
    FakeLiving second = armored(-1.5D, 0.5D, CHESTPLATE);
    FakeLiving bare = k.zombie(0.5D, 2.5D);

    k.smash(first, 4F);

    assertThat(first.equipment(EquipmentSlot.CHEST).isEmpty()).isTrue();
    assertThat(second.equipment(EquipmentSlot.CHEST).isEmpty()).isTrue();
    assertThat(bare.equipment(EquipmentSlot.CHEST).isEmpty()).isTrue();
    assertThat(ingots()).isEqualTo(2);
  }

  @Test
  void aLevelChangeStripsMorePiecesAndReturnsMoreMaterial() {
    learn(3);
    FakeLiving zombie = armored(1.5D, 0.5D, CHESTPLATE);
    zombie.setEquipment(EquipmentSlot.HEAD, new FakeItem(HELMET, 1));
    zombie.setEquipment(EquipmentSlot.LEGS, new FakeItem(LEGGINGS, 1));
    zombie.setEquipment(EquipmentSlot.FEET, new FakeItem(BOOTS, 1));

    k.smash(zombie, 4F);

    for (EquipmentSlot slot : List.of(EquipmentSlot.CHEST, EquipmentSlot.HEAD, EquipmentSlot.LEGS, EquipmentSlot.FEET)) {
      assertThat(zombie.equipment(slot).isEmpty()).isTrue();
    }
    assertThat(ingots()).isEqualTo(2);
  }

  @Test
  void levelTwoTakesTwoPiecesChestFirst() {
    learn(2);
    FakeLiving zombie = armored(1.5D, 0.5D, CHESTPLATE);
    zombie.setEquipment(EquipmentSlot.HEAD, new FakeItem(HELMET, 1));
    zombie.setEquipment(EquipmentSlot.LEGS, new FakeItem(LEGGINGS, 1));
    zombie.setEquipment(EquipmentSlot.FEET, new FakeItem(BOOTS, 1));

    k.smash(zombie, 4F);

    assertThat(zombie.equipment(EquipmentSlot.CHEST).isEmpty()).isTrue();
    assertThat(zombie.equipment(EquipmentSlot.LEGS).isEmpty()).isTrue();
    assertThat(zombie.equipment(EquipmentSlot.HEAD).isEmpty()).isFalse();
    assertThat(zombie.equipment(EquipmentSlot.FEET).isEmpty()).isFalse();
  }

  @Test
  void aMobOutsideTheSmashReachKeepsItsArmor() {
    learn(1);
    FakeLiving near = armored(1.5D, 0.5D, CHESTPLATE);
    FakeLiving far = armored(1.5D, 9.5D, CHESTPLATE);

    k.smash(near, 4F);

    assertThat(far.equipment(EquipmentSlot.CHEST).type()).isEqualTo(CHESTPLATE);
  }

  @Test
  void aPlayerKeepsEveryPieceOfArmor() {
    learn(3);
    FakeLiving zombie = armored(1.5D, 0.5D, CHESTPLATE);
    FakePlayer other = new FakePlayer("Other", new Loc(k.bench.world, 0.5D, SignatureBench.Y, 1.5D));
    k.bench.world.add(other);
    other.inventory().setArmor(EquipmentSlot.CHEST, new FakeItem(CHESTPLATE, 1));

    k.smash(zombie, 4F);

    assertThat(other.inventory().armor(EquipmentSlot.CHEST).type()).isEqualTo(CHESTPLATE);
  }

  @Test
  void gearAMobPickedUpComesOffButGivesNothing() {
    learn(3);
    FakeLiving zombie = armored(1.5D, 0.5D, CHESTPLATE);
    zombie.setEquipmentDropChance(EquipmentSlot.CHEST, 2F);

    k.smash(zombie, 4F);

    assertThat(zombie.equipment(EquipmentSlot.CHEST).isEmpty()).isTrue();
    assertThat(ingots()).isZero();
  }

  @Test
  void aFarmedMobGivesNothing() {
    learn(3);
    FakeLiving zombie = armored(1.5D, 0.5D, CHESTPLATE);
    MobOrigin.record(zombie, CreatureSpawnEvent.Reason.SPAWNER);

    k.smash(zombie, 4F);

    assertThat(ingots()).isZero();
  }

  @Test
  void aMobWithoutAMaceSmashLosesNothing() {
    learn(3);
    k.bench.player.holding(FakeItem.tool("iron_sword", 250));
    FakeLiving zombie = armored(1.5D, 0.5D, CHESTPLATE);

    k.smash(zombie, 4F);

    assertThat(zombie.equipment(EquipmentSlot.CHEST).type()).isEqualTo(CHESTPLATE);
  }

  private void learn(int level) {
    k.learn(AbilitySlot.FIRST, level, ScrapSmash.class);
    k.bench.upgrade("crafting", Unmaker.class, 1);
  }

  private FakeLiving armored(double x, double z, Id chest) {
    FakeLiving zombie = k.zombie(x, z);
    zombie.setEquipment(EquipmentSlot.CHEST, new FakeItem(chest, 1));
    return zombie;
  }

  private int ingots() {
    int total = 0;
    for (ItemEntityRef drop : k.bench.world.items()) {
      ItemRef item = drop.item();
      if (item.type().equals(INGOT)) {
        total += item.amount();
      }
    }
    return total;
  }

  /** An iron chestplate is eight ingots, so breaking it down is worth less than the piece. */
  private static final class IronValues implements MaterialValuePort {
    @Override
    public List<MaterialRecipe> recipesFor(Id material) {
      if (!CHESTPLATE.equals(material)) {
        return List.of();
      }
      return List.of(new MaterialRecipe(new ArrayList<>(List.of(new MaterialCount(INGOT, 8))),
          new MaterialCount(CHESTPLATE, 1), MaterialRecipe.Kind.CRAFTING));
    }

    @Override
    public boolean breaksInstantly(Id material) {
      return false;
    }
  }
}
