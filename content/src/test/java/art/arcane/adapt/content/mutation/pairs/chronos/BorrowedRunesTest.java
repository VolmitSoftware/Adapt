package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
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
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Enchanting, first ability: Borrowed Runes raises enchantments past their maximum for stored time. */
class BorrowedRunesTest {
  private static final double BASE = 7D;
  private static final double EPS = 1.0E-6D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private BorrowedRunes runes;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillEnchanting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("chronos", "enchanting", AbilitySlot.FIRST, level);
    runes = bench.handler("chronos", "enchanting", AbilitySlot.FIRST, BorrowedRunes.class);
  }

  private void carry(double seconds) {
    bench.player.inventory().setItem(9, ChronoTimeBottle.withStoredSeconds(seconds));
  }

  private double stored() {
    return ChronoTimeBottle.getStoredSeconds(bench.player.inventory().item(9));
  }

  private FakeLiving foe() {
    return MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2D);
  }

  private double strike(FakeLiving target) {
    return bench.adapt.post(new EntityDamageByEntityEvent(target, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), BASE, false, FinalDamage.IDENTITY)).damage();
  }

  private double take(double damage) {
    return take(damage, DamageCause.ENTITY_ATTACK);
  }

  private double take(double damage, DamageCause cause) {
    return bench.adapt.post(new EntityDamageEvent(bench.player, cause, Id.minecraft("mob_attack"), damage,
        FinalDamage.IDENTITY)).damage();
  }

  @Test
  void sharpnessActsOneHigher() {
    learn(1);
    carry(100D);
    bench.player.inventory().setMainHand(FakeItem.tool("iron_sword", 250).enchant("sharpness", 5));

    assertThat(strike(foe())).isCloseTo(BASE + 0.5D, within(EPS));
  }

  @Test
  void aHigherLevelRaisesSharpnessTwoHigher() {
    learn(3);
    carry(100D);
    bench.player.inventory().setMainHand(FakeItem.tool("iron_sword", 250).enchant("sharpness", 5));

    assertThat(strike(foe())).isCloseTo(BASE + 1D, within(EPS));
  }

  @Test
  void protectionRaisesOneLevelForTheWholeSet() {
    learn(1);
    for (EquipmentSlot slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)) {
      bench.player.inventory().setArmor(slot, FakeItem.tool("netherite_chestplate", 400).enchant("protection", 3));
    }
    carry(100D);
    runes.getConfig().protectionRaise = 0;
    double plain = take(10D);
    runes.getConfig().protectionRaise = 1;

    assertThat(take(10D, DamageCause.ENTITY_SWEEP_ATTACK)).isCloseTo(plain * (1D - 13 * 0.04D) / (1D - 12 * 0.04D), within(EPS));
  }

  @Test
  void ascendedLevelsAreNotRaisedFurther() {
    learn(1);
    carry(100D);
    bench.player.inventory().setMainHand(FakeItem.tool("iron_sword", 250).enchant("sharpness", 6));

    assertThat(strike(foe())).isCloseTo(BASE, within(EPS));
  }

  @Test
  void anAscendedLevelStillGainsAtTheHigherMutationLevel() {
    learn(3);
    carry(100D);
    bench.player.inventory().setMainHand(FakeItem.tool("iron_sword", 250).enchant("sharpness", 6));

    assertThat(strike(foe())).isCloseTo(BASE + 0.5D, within(EPS));
  }

  @Test
  void efficiencyUsesHasteWhereTheAttributeIsMissing() {
    learn(1);
    carry(100D);
    bench.player.withoutAttributes(Attributes.MINING_EFFICIENCY);
    bench.player.inventory().setMainHand(FakeItem.tool("iron_pickaxe", 250).enchant("efficiency", 5));

    dig();

    assertThat(bench.player.hasEffect(Id.minecraft("haste"))).isTrue();
  }

  @Test
  void efficiencyUsesTheAttributeWhereItExists() {
    learn(1);
    carry(100D);
    bench.player.inventory().setMainHand(FakeItem.tool("iron_pickaxe", 250).enchant("efficiency", 5));

    dig();

    assertThat(bench.player.modifier(Attributes.MINING_EFFICIENCY, Id.adapt("chronos/borrowed_runes")).amount())
        .isCloseTo(36D - 25D, within(EPS));
    assertThat(bench.player.hasEffect(Id.minecraft("haste"))).isFalse();
  }

  private void dig() {
    bench.adapt.post(new BlockDamageEvent(bench.player, bench.world.blockAt(1, SignatureBench.Y, 1),
        bench.player.inventory().mainHand(), false));
  }

  @Test
  void lootEnchantsAreNeverRaised() {
    learn(3);
    carry(100D);
    ItemRef sword = FakeItem.tool("iron_sword", 250).enchant("looting", 3).enchant("fortune", 3);
    bench.player.inventory().setMainHand(sword);

    assertThat(strike(foe())).isCloseTo(BASE, within(EPS));
    assertThat(stored()).isEqualTo(100D);
  }

  @Test
  void nothingIsWrittenToTheItem() {
    learn(3);
    carry(100D);
    ItemRef sword = FakeItem.tool("iron_sword", 250).enchant("sharpness", 5).enchant("unbreaking", 3);
    bench.player.inventory().setMainHand(sword);
    Map<Id, Integer> before = Map.copyOf(sword.enchantments());

    strike(foe());

    assertThat(bench.player.inventory().mainHand().enchantments()).isEqualTo(before);
  }

  @Test
  void costsStoredTimeWhileInUse() {
    learn(1);
    runes.getConfig().useMillisPerStrike = 20_000L;
    carry(100D);
    bench.player.inventory().setMainHand(FakeItem.tool("iron_sword", 250).enchant("sharpness", 5));

    strike(foe());

    assertThat(stored()).isEqualTo(99D);
  }

  @Test
  void withoutStoredTimeNothingIsRaised() {
    learn(3);
    carry(0D);
    bench.player.inventory().setMainHand(FakeItem.tool("iron_sword", 250).enchant("sharpness", 5));

    assertThat(strike(foe())).isCloseTo(BASE, within(EPS));
  }

  @Test
  void withoutTheMutationNothingIsRaised() {
    carry(100D);
    bench.player.inventory().setMainHand(FakeItem.tool("iron_sword", 250).enchant("sharpness", 5));

    assertThat(strike(foe())).isCloseTo(BASE, within(EPS));
    assertThat(stored()).isEqualTo(100D);
  }
}
