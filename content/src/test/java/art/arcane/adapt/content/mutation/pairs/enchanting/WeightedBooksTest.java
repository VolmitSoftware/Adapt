package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingScripts;
import art.arcane.adapt.content.mutation.pairs.CombatMath;
import art.arcane.adapt.content.mutation.pairs.EnchantBoost;
import art.arcane.adapt.content.mutation.pairs.MaceSmash;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareResultEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Enchanting leading Kinetics, first ability: Weighted Books turns books into mace enchantments past their maximums. */
class WeightedBooksTest {
  private static final Id DENSITY = Id.minecraft("density");
  private static final Id BREACH = Id.minecraft("breach");
  private static final Id WIND_BURST = Id.minecraft("wind_burst");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillKinetics.class));
  }

  @AfterEach
  void stop() {
    EnchantingScripts.unhook();
    bench.close();
  }

  private void learn(int level) {
    bench.ability("enchanting", "kinetics", AbilitySlot.FIRST, level);
    assertThat(bench.handler("enchanting", "kinetics", AbilitySlot.FIRST, WeightedBooks.class)).isNotNull();
  }

  private void relearn(int level) {
    bench.kit.learn("enchanting", "kinetics", AbilitySlot.FIRST, level);
  }

  private ItemRef convert(ItemRef mace, String book, int level) {
    InventoryClickEvent click = Moves.bookClick(bench, mace, Moves.book(book, level));
    assertThat(click.isCancelled()).isTrue();
    return click.currentItem();
  }

  private ItemRef carry(ItemRef mace) {
    bench.player.holding(mace);
    EnchantingScripts.settle(bench.player);
    return bench.player.inventory().mainHand();
  }

  @Test
  void featherFallingFourBecomesDensitySixAtLevelThreeAsAScriptEntry() {
    learn(3);

    ItemRef mace = convert(FakeItem.tool("mace", 500), "feather_falling", 4);

    assertThat(mace.enchantmentLevel(DENSITY)).isEqualTo(5);
    assertThat(EnchantingScripts.scripted(mace)).containsExactly(DENSITY);
    assertThat(carry(mace).enchantmentLevel(DENSITY)).isEqualTo(6);
  }

  @Test
  void eachLevelAddsItsBonusToTheBooksLevel() {
    learn(1);
    assertThat(convert(FakeItem.tool("mace", 500), "feather_falling", 4).enchantmentLevel(DENSITY)).isEqualTo(4);
    relearn(2);
    ItemRef second = convert(FakeItem.tool("mace", 500), "feather_falling", 4);
    assertThat(second.enchantmentLevel(DENSITY)).isEqualTo(5);
    assertThat(EnchantingScripts.scripted(second)).isEmpty();
    relearn(3);
    assertThat(carry(convert(FakeItem.tool("mace", 500), "feather_falling", 4)).enchantmentLevel(DENSITY)).isEqualTo(6);
  }

  @Test
  void aScriptedLevelNeedsTheAbilityLevelThatWroteIt() {
    learn(3);
    ItemRef mace = convert(FakeItem.tool("mace", 500), "feather_falling", 4);

    relearn(2);

    assertThat(carry(mace).enchantmentLevel(DENSITY)).isEqualTo(5);
  }

  @Test
  void threeScriptEntriesStayAwakeTogetherWithoutSoulforged() {
    learn(3);
    ItemRef mace = convert(FakeItem.tool("mace", 500), "feather_falling", 5);
    mace = convert(mace, "knockback", 5);
    mace = convert(mace, "protection", 5);

    assertThat(EnchantingScripts.scripted(mace)).containsExactlyInAnyOrder(DENSITY, WIND_BURST, BREACH);
    ItemRef carried = carry(mace);
    assertThat(carried.enchantmentLevel(DENSITY)).isEqualTo(6);
    assertThat(carried.enchantmentLevel(WIND_BURST)).isEqualTo(6);
    assertThat(carried.enchantmentLevel(BREACH)).isEqualTo(6);
  }

  @Test
  void aBookNeverRaisesAnEnchantmentPastItsCeiling() {
    learn(3);

    ItemRef mace = convert(FakeItem.tool("mace", 500), "feather_falling", 9);

    assertThat(carry(mace).enchantmentLevel(DENSITY)).isEqualTo(6);
  }

  @Test
  void anotherCarrierReadsVanillaLevels() {
    learn(3);
    ItemRef mace = convert(FakeItem.tool("mace", 500), "feather_falling", 4);
    FakePlayer rival = bench.platform.player("Rival", 5D, SignatureBench.Y, 5D);
    rival.holding(mace);

    EnchantingScripts.settle(rival);

    assertThat(rival.inventory().mainHand().enchantmentLevel(DENSITY)).isEqualTo(5);
  }

  @Test
  void anAnvilResultDropsTheScriptLevels() {
    learn(3);
    ItemRef raised = carry(convert(FakeItem.tool("mace", 500), "feather_falling", 4)).copy();
    assertThat(raised.enchantmentLevel(DENSITY)).isEqualTo(6);

    PrepareResultEvent anvil = bench.adapt.post(new PrepareResultEvent(bench.player, InventoryKind.ANVIL,
        List.of(raised, FakeItem.of("diamond")), raised.copy()));

    assertThat(anvil.result().enchantmentLevel(DENSITY)).isEqualTo(5);
  }

  @Test
  void aSwordAndAMaceWithoutTheAbilityAreLeftAlone() {
    learn(3);
    InventoryClickEvent sword = Moves.bookClick(bench, FakeItem.tool("iron_sword", 250), Moves.book("feather_falling", 4));
    assertThat(sword.isCancelled()).isFalse();
    relearn(0);
    InventoryClickEvent plain = Moves.bookClick(bench, FakeItem.tool("mace", 500), Moves.book("feather_falling", 4));
    assertThat(plain.isCancelled()).isFalse();
  }

  @Test
  void densityAndBreachBothActAgainstMobs() {
    learn(3);
    FakePlayer attacker = bench.player;
    attacker.holding(FakeItem.tool("mace", 500).enchant("density", 5).enchant("breach", 4));
    attacker.setFallDistance(10F);
    double amount = MaceSmash.MACE_DAMAGE + MaceSmash.bonus(10D, 5);

    EntityDamageByEntityEvent hit = bench.kit.hit(attacker, art.arcane.adapt.testkit.MutationKit.zombie(bench.world, 0.5D,
        SignatureBench.Y, 2D), amount, false);

    assertThat(hit.damage()).isCloseTo(amount, within(1.0E-6D));
  }

  @Test
  void againstAPlayerOnlyTheLargerOfDensityAndBreachActs() {
    learn(3);
    FakePlayer rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2D);
    rival.setAttributeBase(Attributes.ARMOR, 20D);
    bench.player.holding(FakeItem.tool("mace", 500).enchant("density", 5).enchant("breach", 4));
    bench.player.setFallDistance(10F);
    double armor = 20D;
    double open = armor * (1D - EnchantBoost.breachShare(4));
    double amount = MaceSmash.MACE_DAMAGE + MaceSmash.bonus(10D, 5);

    EntityDamageByEntityEvent hit = bench.kit.hit(bench.player, rival, amount, false);

    assertThat(CombatMath.armorReduced(hit.damage(), open, 0D))
        .isCloseTo(CombatMath.armorReduced(amount, armor, 0D), within(1.0E-3D));
  }

  @Test
  void aShortFallLetsBreachWinInPvp() {
    learn(3);
    FakePlayer rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2D);
    rival.setAttributeBase(Attributes.ARMOR, 20D);
    bench.player.holding(FakeItem.tool("mace", 500).enchant("density", 5).enchant("breach", 4));
    bench.player.setFallDistance(2F);
    double amount = MaceSmash.MACE_DAMAGE + MaceSmash.bonus(2D, 5);

    EntityDamageByEntityEvent hit = bench.kit.hit(bench.player, rival, amount, false);

    assertThat(hit.damage()).isCloseTo(MaceSmash.MACE_DAMAGE + MaceSmash.bonus(2D, 0), within(1.0E-6D));
  }

  @Test
  void aMaceHoldingOnlyOneOfThemIsNotTouchedInPvp() {
    learn(3);
    FakePlayer rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2D);
    bench.player.holding(FakeItem.tool("mace", 500).enchant("density", 5));
    bench.player.setFallDistance(10F);
    double amount = MaceSmash.MACE_DAMAGE + MaceSmash.bonus(10D, 5);

    assertThat(bench.kit.hit(bench.player, rival, amount, false).damage()).isCloseTo(amount, within(1.0E-6D));
  }
}
