package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Architect leading Golemancy, third ability: Masonry Plating bolts blocks onto a bound golem as armor. */
class MasonryPlatingTest {
  private static final Id OBSIDIAN = Id.minecraft("obsidian");
  private static final Id STONE = Id.minecraft("stone");
  private static final Id DEEPSLATE = Id.minecraft("deepslate");

  @TempDir
  Path data;

  private ArchitectRig rig;
  private GolemancyFixture golems;

  @Test
  void allEightMountsKeepTheirOwnBlockIdsWithoutCuttingText() {
    List<Id> blocks = List.of(STONE, OBSIDIAN, DEEPSLATE, Id.minecraft("polished_blackstone_bricks"),
        Id.parse("example:weathered_silvery_cobblestone"), STONE, OBSIDIAN, DEEPSLATE);
    FxArgs args = MasonryPlating.plateArgs(blocks);
    assertThat(args.integer("count", 0)).isEqualTo(8);
    for (int i = 0; i < blocks.size(); i++) {
      assertThat(args.id("plate" + i, null)).isEqualTo(blocks.get(i));
    }
  }

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "golemancy", SkillGolemancy.class);
    golems = new GolemancyFixture(rig.bench);
    rig.bench.platform.items().hardness("obsidian", 50F, 1200F).hardness("stone", 1.5F, 6F).hardness("deepslate", 3F, 6F);
  }

  @AfterEach
  void stop() {
    golems.close();
    rig.close();
  }

  @Test
  void aBlockInHandBoltsOntoYourGolemAndAddsArmor() {
    MasonryPlating plating = rig.learn(AbilitySlot.THIRD, 1, MasonryPlating.class);
    RigMob golem = golems.golem(5, 5);

    bolt(golem, "stone", 2);

    assertThat(golem.attributeValue(Attributes.ARMOR)).isCloseTo(4D, within(0.01D));
    assertThat(plating.plateArmor(STONE)).isEqualTo(2);
    assertThat(rig.bench.player.inventory().mainHand().isEmpty()).isTrue();
  }

  @Test
  void armorFollowsTheBlocksHardness() {
    MasonryPlating plating = rig.learn(AbilitySlot.THIRD, 1, MasonryPlating.class);

    assertThat(plating.plateArmor(STONE)).isEqualTo(2);
    assertThat(plating.plateArmor(DEEPSLATE)).isEqualTo(3);
    assertThat(plating.plateArmor(OBSIDIAN)).isEqualTo(6);
  }

  @Test
  void platesStopAtTheLevelCapAndTheExtraBlocksStayInHand() {
    rig.learn(AbilitySlot.THIRD, 1, MasonryPlating.class);
    RigMob golem = golems.golem(5, 5);

    bolt(golem, "stone", 6);

    assertThat(rig.bench.player.inventory().mainHand().amount()).isEqualTo(2);
    assertThat(golem.attributeValue(Attributes.ARMOR)).isCloseTo(8D, within(0.01D));
  }

  @Test
  void theLevelsRaisePlateCountAndArmorCap() {
    rig.learn(AbilitySlot.THIRD, 1, MasonryPlating.class);
    RigMob low = golems.golem(5, 5);
    bolt(low, "obsidian", 8);
    double lowArmor = low.attributeValue(Attributes.ARMOR);
    rig.bench.kit.learn("architect", "golemancy", AbilitySlot.THIRD, 3);
    RigMob high = golems.golem(9, 9);

    bolt(high, "obsidian", 8);

    assertThat(lowArmor).isCloseTo(10D, within(0.01D));
    assertThat(high.attributeValue(Attributes.ARMOR)).isCloseTo(20D, within(0.01D));
  }

  @Test
  void fourPlatesStopKnockbackAndFewerDoNot() {
    rig.learn(AbilitySlot.THIRD, 1, MasonryPlating.class);
    RigMob golem = golems.golem(5, 5);

    bolt(golem, "stone", 3);
    double three = golem.attributeValue(Attributes.KNOCKBACK_RESISTANCE);
    bolt(golem, "stone", 1);

    assertThat(three).isZero();
    assertThat(golem.attributeValue(Attributes.KNOCKBACK_RESISTANCE)).isCloseTo(1D, within(0.01D));
  }

  @Test
  void aHeavyHitKnocksTheNewestPlateOffAsAnItemAndALightOneDoesNot() {
    rig.learn(AbilitySlot.THIRD, 1, MasonryPlating.class);
    RigMob golem = golems.golem(5, 5);
    bolt(golem, "stone", 2);

    hit(golem, DamageCause.ENTITY_ATTACK, 4D);
    assertThat(rig.bench.count(STONE)).isZero();
    hit(golem, DamageCause.ENTITY_ATTACK, 6D);

    assertThat(rig.bench.count(STONE)).isEqualTo(1);
    assertThat(golem.attributeValue(Attributes.ARMOR)).isCloseTo(2D, within(0.01D));
  }

  @Test
  void obsidianPlatesStopFireAndStonePlatesDoNot() {
    rig.learn(AbilitySlot.THIRD, 1, MasonryPlating.class);
    RigMob stone = golems.golem(5, 5);
    RigMob obsidian = golems.golem(9, 9);
    bolt(stone, "stone", 1);
    bolt(obsidian, "obsidian", 1);

    EntityDamageEvent onStone = hit(stone, DamageCause.LAVA, 4D);
    EntityDamageEvent onObsidian = hit(obsidian, DamageCause.LAVA, 4D);

    assertThat(onStone.isCancelled()).isFalse();
    assertThat(onObsidian.isCancelled()).isTrue();
  }

  @Test
  void platesSurviveTheGolemSleepingAndWaking() {
    MasonryPlating plating = rig.learn(AbilitySlot.THIRD, 1, MasonryPlating.class);
    RigMob golem = golems.golem(5, 5);
    bolt(golem, "obsidian", 4);

    RigMob woken = golems.rewake(golem);
    plating.onTick();
    rig.bench.advance(2);

    assertThat(woken.attributeValue(Attributes.ARMOR)).isCloseTo(10D, within(0.01D));
    assertThat(woken.attributeValue(Attributes.KNOCKBACK_RESISTANCE)).isCloseTo(1D, within(0.01D));
  }

  @Test
  void plateDropWithTheGolemOnceAndNeverAgain() {
    rig.learn(AbilitySlot.THIRD, 1, MasonryPlating.class);
    RigMob golem = golems.golem(5, 5);
    bolt(golem, "stone", 3);

    EntityDeathEvent first = rig.bench.adapt.post(new EntityDeathEvent(golem, null, null, null, DamageCause.ENTITY_ATTACK,
        new ArrayList<>(), 0));
    EntityDeathEvent second = rig.bench.adapt.post(new EntityDeathEvent(golem, null, null, null, DamageCause.ENTITY_ATTACK,
        new ArrayList<>(), 0));

    assertThat(first.drops()).hasSize(3).allSatisfy((ItemRef item) -> assertThat(item.type()).isEqualTo(STONE));
    assertThat(second.drops()).isEmpty();
  }

  @Test
  void aStrangersGolemTakesNoPlates() {
    rig.learn(AbilitySlot.THIRD, 1, MasonryPlating.class);
    RigMob golem = golems.golem(5, 5);
    golems.handleOf(golem);
    org.mockito.Mockito.when(golems.handleOf(golem).owner()).thenReturn(java.util.UUID.randomUUID());

    bolt(golem, "stone", 2);

    assertThat(rig.bench.player.inventory().mainHand().amount()).isEqualTo(2);
    assertThat(golem.attributeValue(Attributes.ARMOR)).isZero();
  }

  @Test
  void aBlockThatIsNotABlockDoesNotPlate() {
    rig.learn(AbilitySlot.THIRD, 1, MasonryPlating.class);
    RigMob golem = golems.golem(5, 5);
    rig.bench.platform.items().durability("iron_pickaxe", 250);

    bolt(golem, "iron_pickaxe", 1);

    assertThat(golem.attributeValue(Attributes.ARMOR)).isZero();
  }

  private void bolt(RigMob golem, String type, int amount) {
    rig.bench.player.holding(new FakeItem(Id.minecraft(type), amount));
    rig.bench.adapt.post(new PlayerInteractEntityEvent(rig.bench.player, golem, Hand.MAIN_HAND, new Vec3(0D, 1D, 0D)));
    rig.bench.advance(120);
  }

  private EntityDamageEvent hit(RigMob golem, DamageCause cause, double amount) {
    return rig.bench.adapt.post(new EntityDamageEvent(golem, cause, Id.minecraft("mob_attack"), amount, FinalDamage.IDENTITY));
  }
}
