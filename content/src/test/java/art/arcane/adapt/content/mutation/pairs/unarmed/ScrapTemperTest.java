package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.CombatMath;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Unarmed leading Crafting, first ability: Scrap Temper breaks gear into Temper and punches burn it. */
class ScrapTemperTest {
  private static final double BASE = 10D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedCueSpy cues;
  private ScrapTemper temper;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillCrafting.class));
    cues = new UnarmedCueSpy();
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
    zombie.setAttributeBase(Attributes.ARMOR, 0D);
    bench.player.holding(FakeItem.empty());
  }

  @AfterEach
  void stop() {
    cues.close();
    bench.close();
  }

  private ScrapTemper learn(int level) {
    bench.ability("unarmed", "crafting", AbilitySlot.FIRST, level);
    temper = bench.handler("unarmed", "crafting", AbilitySlot.FIRST, ScrapTemper.class);
    return temper;
  }

  private PlayerSwapHandItemsEvent press() {
    bench.player.setSneaking(true);
    return bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player, bench.player.inventory().offHand(),
        bench.player.inventory().mainHand()));
  }

  private void breakDown(ItemRef item) {
    bench.player.holding(item);
    press();
    press();
  }

  private static void sleepPast(long millis) {
    long until = System.currentTimeMillis() + millis + 5L;
    while (System.currentTimeMillis() <= until) {
      Thread.onSpinWait();
    }
  }

  private double punch(FakeLiving target) {
    bench.player.holding(FakeItem.empty());
    bench.player.setSneaking(false);
    return bench.kit.hit(bench.player, target, BASE, false).damage();
  }

  private void fill(int amount) {
    int added = temper.add(bench.player, amount);
    assertThat(added).isEqualTo(amount);
  }

  @Test
  void aDoublePressBreaksTheItemOnceAndAddsTemperByMaterial() {
    learn(1);

    breakDown(FakeItem.of("iron_sword"));

    assertThat(bench.player.inventory().mainHand().isEmpty()).isTrue();
    assertThat(temper.held(bench.player)).isEqualTo(4);
    assertThat(cues.sent("scrap_temper")).isTrue();
  }

  @Test
  void aSinglePressChangesNothingAndKeepsTheSwapFromHappening() {
    learn(1);
    bench.player.holding(FakeItem.of("iron_sword"));

    PlayerSwapHandItemsEvent swap = press();

    assertThat(swap.isCancelled()).isTrue();
    assertThat(bench.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("iron_sword"));
    assertThat(temper.held(bench.player)).isZero();
  }

  @Test
  void aLatePressOnlyArmsAgain() {
    learn(1);
    temper.getConfig().confirmMillis = 20L;
    bench.player.holding(FakeItem.of("iron_sword"));
    press();

    sleepPast(temper.getConfig().confirmMillis);
    press();

    assertThat(bench.player.inventory().mainHand().isEmpty()).isFalse();
    assertThat(temper.held(bench.player)).isZero();
  }

  @Test
  void aChangedItemBetweenPressesBreaksNothing() {
    learn(1);
    bench.player.holding(FakeItem.of("iron_sword"));
    press();

    bench.player.holding(FakeItem.of("diamond_sword"));
    press();

    assertThat(bench.player.inventory().mainHand().isEmpty()).isFalse();
    assertThat(temper.held(bench.player)).isZero();
  }

  @Test
  void anUnbreakableItemOrAStandingPlayerIsLeftAlone() {
    learn(1);
    bench.player.holding(FakeItem.of("apple"));
    assertThat(press().isCancelled()).isFalse();
    press();

    bench.player.holding(FakeItem.of("iron_sword"));
    bench.player.setSneaking(false);
    PlayerSwapHandItemsEvent swap = bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player,
        bench.player.inventory().offHand(), bench.player.inventory().mainHand()));

    assertThat(swap.isCancelled()).isFalse();
    assertThat(temper.held(bench.player)).isZero();
  }

  @Test
  void everyMaterialTierGivesItsTemper() {
    learn(3);

    assertThat(temper.value(FakeItem.of("leather_helmet"))).isEqualTo(2);
    assertThat(temper.value(FakeItem.of("wooden_axe"))).isEqualTo(2);
    assertThat(temper.value(FakeItem.of("golden_sword"))).isEqualTo(2);
    assertThat(temper.value(FakeItem.of("stone_pickaxe"))).isEqualTo(3);
    assertThat(temper.value(FakeItem.of("chainmail_chestplate"))).isEqualTo(3);
    assertThat(temper.value(FakeItem.of("iron_leggings"))).isEqualTo(4);
    assertThat(temper.value(FakeItem.of("copper_boots"))).isEqualTo(4);
    assertThat(temper.value(FakeItem.of("crossbow"))).isEqualTo(4);
    assertThat(temper.value(FakeItem.of("bow"))).isEqualTo(2);
    assertThat(temper.value(FakeItem.of("diamond_chestplate"))).isEqualTo(6);
    assertThat(temper.value(FakeItem.of("netherite_sword"))).isEqualTo(10);
    assertThat(temper.value(FakeItem.of("apple"))).isZero();
  }

  @Test
  void eachEnchantmentLevelAddsOne() {
    learn(1);

    breakDown(FakeItem.of("iron_sword").enchant("sharpness", 3).enchant("unbreaking", 2));

    assertThat(temper.held(bench.player)).isEqualTo(4 + 5);
  }

  @Test
  void theStoreStopsAtTheCapOfEachLevel() {
    learn(1);
    fill(62);

    breakDown(FakeItem.of("netherite_sword"));

    assertThat(temper.held(bench.player)).isEqualTo(64);
    assertThat(temper.cap(bench.player)).isEqualTo(64);

    bench.player.holding(FakeItem.of("iron_sword"));
    press();
    press();
    assertThat(bench.player.inventory().mainHand().isEmpty()).isFalse();
    assertThat(temper.held(bench.player)).isEqualTo(64);
  }

  @Test
  void theCapRisesWithTheLevel() {
    learn(1);
    assertThat(temper.cap(bench.player)).isEqualTo(64);

    bench.kit.learn("unarmed", "crafting", AbilitySlot.FIRST, 3);

    assertThat(temper.cap(bench.player)).isEqualTo(192);
  }

  @Test
  void aBareHandPunchOnAHostileSpendsOneAndAddsDamage() {
    learn(1);
    fill(5);

    double hit = punch(zombie);

    assertThat(hit).isCloseTo(BASE + 2D, within(1.0E-9D));
    assertThat(temper.held(bench.player)).isEqualTo(4);
  }

  @Test
  void theBonusRisesWithTheLevel() {
    learn(3);
    fill(5);

    assertThat(punch(zombie)).isCloseTo(BASE + 4D, within(1.0E-9D));
  }

  @Test
  void aPunchBitesThroughTheTargetsArmor() {
    learn(1);
    fill(5);
    zombie.setAttributeBase(Attributes.ARMOR, 20D);
    EntityDamageByEntityEvent hit = bench.kit.hit(bench.player, zombie, BASE, false);

    double boosted = BASE + 2D;
    double armor = zombie.attributeValue(Attributes.ARMOR);
    double toughness = zombie.attributeValue(Attributes.ARMOR_TOUGHNESS);
    double wanted = (0.25D * boosted) + (0.75D * CombatMath.armorReduced(boosted, armor, toughness));
    assertThat(armor).isEqualTo(20D);
    assertThat(hit.damage()).isGreaterThan(boosted);
    assertThat(CombatMath.armorReduced(hit.damage(), armor, toughness)).isCloseTo(wanted, within(1.0E-6D));
  }

  @Test
  void withoutTemperAPunchIsOrdinary() {
    learn(1);

    assertThat(punch(zombie)).isCloseTo(BASE, within(1.0E-9D));
  }

  @Test
  void aToolInHandSpendsNothing() {
    learn(1);
    fill(5);
    bench.player.holding(FakeItem.of("iron_sword"));

    double hit = bench.kit.hit(bench.player, zombie, BASE, false).damage();

    assertThat(hit).isCloseTo(BASE, within(1.0E-9D));
    assertThat(temper.held(bench.player)).isEqualTo(5);
  }

  @Test
  void neutralMobsAndPetsDoNotSpendTemper() {
    learn(1);
    fill(5);
    FakeLiving cow = bench.world.add(new FakeLiving(Id.minecraft("cow"),
        new Loc(bench.world, 1.5D, SignatureBench.Y, 1.5D)));
    FakeLiving pet = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 1.5D);
    pet.setTameOwner(bench.player.uuid());

    assertThat(punch(cow)).isCloseTo(BASE, within(1.0E-9D));
    assertThat(punch(pet)).isCloseTo(BASE, within(1.0E-9D));
    assertThat(temper.held(bench.player)).isEqualTo(5);
  }

  @Test
  void playersTakeHalfTheBonus() {
    learn(1);
    fill(5);
    FakePlayer rival = bench.platform.player("Rival", 1.5D, SignatureBench.Y, 1.5D);
    rival.setAttributeBase(Attributes.ARMOR, 0D);

    double hit = punch(rival);

    assertThat(hit).isCloseTo(BASE + 1D, within(1.0E-9D));
    assertThat(temper.held(bench.player)).isEqualTo(4);
  }

  @Test
  void theStoreSurvivesARelog() {
    learn(1);
    breakDown(FakeItem.of("diamond_sword"));
    assertThat(temper.held(bench.player)).isEqualTo(6);

    bench.restart();
    ScrapTemper again = bench.handler("unarmed", "crafting", AbilitySlot.FIRST, ScrapTemper.class);

    assertThat(again.held(bench.player)).isEqualTo(6);
  }

  @Test
  void aPunchPlaysItsOwnCue() {
    learn(1);
    fill(3);
    bench.player.teleport(new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D, 0F, 0F), TeleportCause.PLUGIN);

    punch(zombie);

    assertThat(cues.sent("scrap_temper")).isTrue();
  }
}
