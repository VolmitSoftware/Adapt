package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingDeconstruction;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.engine.platform.EngineRecipeView;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.RecipeChoice;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Golemancy leading Crafting, second ability: Scrap Hands tears gear off mobs and salvages it. */
class ScrapHandsTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillCrafting.class;
  }

  @Override
  String partner() {
    return "crafting";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.SECOND;
  }

  @Test
  void theThirdGolemHitOnASkeletonAlwaysTearsItsBow() {
    learn(1);
    handler(ScrapHands.class).getConfig().chanceByLevel = new double[]{0D, 0D, 0D};
    List<AdaptEffectEvent> cues = watchCues();
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving skeleton = wearing("skeleton", EquipmentSlot.MAIN_HAND, "bow");

    for (int punch = 0; punch < 2; punch++) {
      rig.hit(skeleton, golem.mob(), 1D);
      assertThat(empty(skeleton, EquipmentSlot.MAIN_HAND)).isFalse();
    }
    rig.hit(skeleton, golem.mob(), 1D);

    assertThat(empty(skeleton, EquipmentSlot.MAIN_HAND)).isTrue();
    assertThat(named(cues, GolemancyDeclarations.CUE_SCRAP_HANDS)).hasSize(1);
  }

  @Test
  void aTornBowDoesNotDropAndItsSlotDropChanceIsZero() {
    learn(1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving skeleton = wearing("skeleton", EquipmentSlot.MAIN_HAND, "bow");
    skeleton.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, 1F);

    for (int punch = 0; punch < 3; punch++) {
      rig.hit(skeleton, golem.mob(), 1D);
    }

    assertThat(skeleton.equipmentDropChance(EquipmentSlot.MAIN_HAND)).isZero();
    assertThat(dropped("bow")).isZero();
  }

  @Test
  void aNaturalMobDropsDeconstructionSalvageAtFullShareOnLevelThree() {
    learn(3);
    helmetRecipe();
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = wearing("zombie", EquipmentSlot.HEAD, "iron_helmet");

    for (int punch = 0; punch < 3; punch++) {
      rig.hit(zombie, golem.mob(), 1D);
    }

    assertThat(empty(zombie, EquipmentSlot.HEAD)).isTrue();
    assertThat(full()).isPositive();
    assertThat(dropped("iron_ingot")).isEqualTo(full());
    assertThat(dropped("iron_helmet")).isZero();
  }

  @Test
  void levelOneDropsHalfTheSalvage() {
    learn(1);
    helmetRecipe();
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = wearing("zombie", EquipmentSlot.HEAD, "iron_helmet");

    for (int punch = 0; punch < 3; punch++) {
      rig.hit(zombie, golem.mob(), 1D);
    }

    assertThat(dropped("iron_ingot")).isPositive().isEqualTo((int) Math.floor(full() * 0.5D));
  }

  @Test
  void aSpawnerMobLosesThePieceButDropsNothing() {
    learn(3);
    helmetRecipe();
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = wearing("zombie", EquipmentSlot.HEAD, "iron_helmet");
    MobOrigin.record(zombie, CreatureSpawnEvent.Reason.SPAWNER);

    for (int punch = 0; punch < 3; punch++) {
      rig.hit(zombie, golem.mob(), 1D);
    }

    assertThat(empty(zombie, EquipmentSlot.HEAD)).isTrue();
    assertThat(dropped("iron_ingot")).isZero();
  }

  @Test
  void aPlayerHitByAGolemLosesNothing() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakePlayer other = bench.platform.player("Other", 3.5D, SignatureBench.Y, 1.5D);
    other.setEquipment(EquipmentSlot.HEAD, FakeItem.of("iron_helmet"));

    for (int punch = 0; punch < 3; punch++) {
      rig.hit(other, golem.mob(), 1D);
    }

    assertThat(empty(other, EquipmentSlot.HEAD)).isFalse();
  }

  @Test
  void anUndeadMobLosesItsHelmetSoDaylightReachesIt() {
    learn(1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = wearing("zombie", EquipmentSlot.HEAD, "iron_helmet");
    zombie.setEquipment(EquipmentSlot.CHEST, FakeItem.of("iron_chestplate"));
    handler(ScrapHands.class).getConfig().chanceByLevel = new double[]{1D, 1D, 1D};

    rig.hit(zombie, golem.mob(), 1D);

    assertThat(empty(zombie, EquipmentSlot.HEAD)).isTrue();
    assertThat(empty(zombie, EquipmentSlot.CHEST)).isFalse();
  }

  @Test
  void aBossIsExcluded() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving wither = wearing("wither", EquipmentSlot.HEAD, "iron_helmet");

    for (int punch = 0; punch < 3; punch++) {
      rig.hit(wither, golem.mob(), 1D);
    }

    assertThat(empty(wither, EquipmentSlot.HEAD)).isFalse();
  }

  @Test
  void aPiglinBruteKeepsItsAxe() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving brute = wearing("piglin_brute", EquipmentSlot.MAIN_HAND, "golden_axe");

    for (int punch = 0; punch < 3; punch++) {
      rig.hit(brute, golem.mob(), 1D);
    }

    assertThat(empty(brute, EquipmentSlot.MAIN_HAND)).isFalse();
  }

  @Test
  void theFirstHitTearsAboutOneInFiveAtLevelOne() {
    learn(1);
    assertThat(firstHitTears(400)).isBetween(40, 120);
  }

  @Test
  void theFirstHitTearsAboutTwoInFiveAtLevelThree() {
    learn(3);
    assertThat(firstHitTears(400)).isBetween(120, 200);
  }

  private int firstHitTears(int mobs) {
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    int torn = 0;
    for (int index = 0; index < mobs; index++) {
      FakeLiving zombie = wearing("zombie", EquipmentSlot.HEAD, "leather_helmet");
      rig.strike(zombie, golem.mob(), 1D);
      torn += empty(zombie, EquipmentSlot.HEAD) ? 1 : 0;
      zombie.remove();
    }
    return torn;
  }

  private FakeLiving wearing(String type, EquipmentSlot slot, String item) {
    FakeLiving mob = mob(type, 3.5D, 1.5D);
    mob.setEquipment(slot, FakeItem.of(item));
    return mob;
  }

  private static boolean empty(LivingRef living, EquipmentSlot slot) {
    ItemRef item = living.equipment(slot);
    return item == null || item.isEmpty();
  }

  private void helmetRecipe() {
    bench.platform.recipes().serverRecipe(new EngineRecipeView(Id.minecraft("iron_helmet"), RecipeView.Kind.SHAPED, List.of("III", "I I"),
        Map.of('I', RecipeChoice.ofTypes(List.of(Id.minecraft("iron_ingot")))), List.of(), FakeItem.of("iron_helmet")));
  }

  /** What Deconstruction gives for a whole helmet through the test recipe. */
  private int full() {
    RecipeView recipe = bench.platform.recipes().recipesFor(FakeItem.of("iron_helmet")).get(0);
    int total = 0;
    for (ItemRef item : CraftingDeconstruction.getDeconstructionOfferings(FakeItem.of("iron_helmet"), recipe)) {
      total += item.amount();
    }
    return total;
  }

  private int dropped(String type) {
    int total = 0;
    for (FakeItemEntity entity : bench.world.items()) {
      if (entity.item().type().equals(Id.minecraft(type))) {
        total += entity.item().amount();
      }
    }
    return total;
  }
}
