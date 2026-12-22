package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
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

/** Brewing leading Enchanting, second ability: Brimming Runes raises enchantments matching a running own brew. */
class BrimmingRunesTest {
  private static final double BASE = 7D;
  private static final double EPS = 1.0E-6D;
  private static final Id MODIFIER = Id.adapt("brewing/brimming_runes");

  @TempDir
  Path data;

  private SignatureBench bench;
  private boolean mutated;
  private BrimmingRunes runes;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillEnchanting.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  private void learn(int level) {
    if (mutated) {
      bench.kit.learn("brewing", "enchanting", AbilitySlot.SECOND, level);
    } else {
      bench.ability("brewing", "enchanting", AbilitySlot.SECOND, level);
      mutated = true;
    }
    runes = bench.handler("brewing", "enchanting", AbilitySlot.SECOND, BrimmingRunes.class);
  }

  /** Drinks {@code potion} and puts its effects on the player, as the server does after the drink event. */
  private void drink(ItemRef potion) {
    BrewTestKit.drink(bench, potion);
    for (EffectInstance effect : Brews.effects(potion)) {
      bench.player.addEffect(effect);
    }
    bench.advance(1);
  }

  private void drinkOwn(Id effect, int ticks) {
    drink(BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, EffectInstance.of(effect, ticks, 0)));
  }

  private FakeLiving zombie() {
    return MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2D);
  }

  private FakeLiving pig() {
    return bench.world.add(new FakeLiving(Id.minecraft("pig"), new Loc(bench.world, 0.5D, SignatureBench.Y, 2D)));
  }

  private double strike(FakeLiving target) {
    return bench.adapt.post(new EntityDamageByEntityEvent(target, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), BASE, false, FinalDamage.IDENTITY)).damage();
  }

  private double take(double damage) {
    return bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"),
        damage, FinalDamage.IDENTITY)).damage();
  }

  private void wear(String enchantment, int level) {
    for (EquipmentSlot slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)) {
      bench.player.inventory().setArmor(slot, FakeItem.tool("iron_chestplate", 240).enchant(enchantment, level));
    }
  }

  private void dig() {
    bench.adapt.post(new BlockDamageEvent(bench.player, bench.world.blockAt(1, SignatureBench.Y, 1),
        bench.player.inventory().mainHand(), false));
  }

  @Test
  void sharpnessBonusAppliesOnlyWithASharpnessSwordInHand() {
    learn(1);
    drinkOwn(BrewTestKit.STRENGTH, 3600);
    bench.player.inventory().setMainHand(FakeItem.tool("iron_sword", 250));
    assertThat(strike(zombie())).isCloseTo(BASE, within(EPS));

    bench.player.inventory().setMainHand(FakeItem.tool("iron_sword", 250).enchant("sharpness", 5));
    assertThat(strike(zombie())).isCloseTo(BASE + 0.5D, within(EPS));
  }

  @Test
  void theTopLevelRaisesWeaponsTwoLevels() {
    learn(3);
    drinkOwn(BrewTestKit.STRENGTH, 3600);
    bench.player.inventory().setMainHand(FakeItem.tool("iron_sword", 250).enchant("sharpness", 5));

    assertThat(strike(zombie())).isCloseTo(BASE + 1D, within(EPS));
  }

  @Test
  void smiteBonusOnlyAgainstUndead() {
    learn(1);
    drinkOwn(BrewTestKit.STRENGTH, 3600);
    bench.player.inventory().setMainHand(FakeItem.tool("iron_sword", 250).enchant("smite", 5));

    assertThat(strike(zombie())).isCloseTo(BASE + 2.5D, within(EPS));
    assertThat(strike(pig())).isCloseTo(BASE, within(EPS));
  }

  @Test
  void fourProtectionFourPiecesStopAtTwentyPoints() {
    learn(2);
    wear("protection", 4);
    drinkOwn(BrewTestKit.RESISTANCE, 3600);
    double capped = 10D * (1D - 20 * 0.04D) / (1D - 16 * 0.04D);

    assertThat(take(10D)).isCloseTo(capped, within(EPS));
    runes.getConfig().armorBonus = 3;
    assertThat(take(10D)).isCloseTo(capped, within(EPS));
  }

  @Test
  void beaconStrengthAfterTheBrewsEndTickGivesNothing() {
    learn(1);
    bench.player.inventory().setMainHand(FakeItem.tool("iron_sword", 250).enchant("sharpness", 5));
    drinkOwn(BrewTestKit.STRENGTH, 40);
    bench.advance(45);
    bench.player.addEffect(EffectInstance.of(BrewTestKit.STRENGTH, 400, 0));

    assertThat(strike(zombie())).isCloseTo(BASE, within(EPS));
  }

  @Test
  void someoneElsesPotionGivesNothing() {
    learn(3);
    bench.player.inventory().setMainHand(FakeItem.tool("iron_sword", 250).enchant("sharpness", 5));
    drink(Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("strength")));

    assertThat(strike(zombie())).isCloseTo(BASE, within(EPS));
  }

  @Test
  void nothingIsWrittenToTheItem() {
    learn(3);
    drinkOwn(BrewTestKit.STRENGTH, 3600);
    ItemRef sword = FakeItem.tool("iron_sword", 250).enchant("sharpness", 5);
    bench.player.inventory().setMainHand(sword);
    Map<Id, Integer> before = Map.copyOf(sword.enchantments());

    strike(zombie());

    assertThat(bench.player.inventory().mainHand().enchantments()).isEqualTo(before);
  }

  @Test
  void efficiencyActsHigherUnderHaste() {
    learn(3);
    drinkOwn(Id.minecraft("haste"), 3600);
    bench.player.inventory().setMainHand(FakeItem.tool("iron_pickaxe", 250).enchant("efficiency", 5));

    dig();

    assertThat(bench.player.modifier(Attributes.MINING_EFFICIENCY, MODIFIER).amount()).isCloseTo(49D - 25D, within(EPS));
  }

  @Test
  void levelOneRaisesOneFamilyAndLevelTwoRaisesAll() {
    learn(1);
    drinkOwn(BrewTestKit.STRENGTH, 3600);
    drinkOwn(Id.minecraft("haste"), 3600);
    bench.player.inventory().setMainHand(FakeItem.tool("iron_pickaxe", 250).enchant("efficiency", 5));
    dig();
    assertThat(bench.player.modifier(Attributes.MINING_EFFICIENCY, MODIFIER)).isNull();

    learn(2);
    dig();
    assertThat(bench.player.modifier(Attributes.MINING_EFFICIENCY, MODIFIER).amount()).isCloseTo(36D - 25D, within(EPS));
  }

  @Test
  void powerIsCarriedOnTheArrow() {
    learn(1);
    drinkOwn(BrewTestKit.STRENGTH, 3600);
    FakeLiving target = zombie();
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), bench.player.location()));
    arrow.setShooter(bench.player);
    arrow.setDamage(2D);
    bench.adapt.post(new EntityShootBowEvent(bench.player, FakeItem.of("bow").enchant("power", 5), FakeItem.of("arrow"),
        arrow, Hand.MAIN_HAND, 1F, true));

    double dealt = bench.adapt.post(new EntityDamageByEntityEvent(target, arrow, bench.player, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), BASE, false, FinalDamage.IDENTITY)).damage();

    assertThat(dealt).isCloseTo(BASE + 2D * 0.25D, within(EPS));
  }

  @Test
  void drinkingARaisingBrewGlintsTheGear() {
    learn(1);
    bench.player.inventory().setMainHand(FakeItem.tool("iron_sword", 250).enchant("sharpness", 5));
    List<AdaptEffectEvent> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.BRIMMING_RUNES);

    drinkOwn(BrewTestKit.STRENGTH, 3600);

    assertThat(cues).hasSize(1);
    assertThat(cues.getFirst().args().text("slot", "")).isEqualTo("hand");
  }
}
