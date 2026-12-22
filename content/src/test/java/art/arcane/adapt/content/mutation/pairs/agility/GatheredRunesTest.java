package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Enchanting, second ability: Gathered Runes turns a top-speed run into a richer opening hit. */
class GatheredRunesTest {
  private static final double BASE = 4D;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillEnchanting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aChargedHitAddsDamagePerEnchantmentLevelAtLevelOne() {
    learn(1);
    holding(sword());
    charge(60);

    assertThat(hit(AgilityMob.at(bench, "pig", 1.5D, 0.5D)).damage()).isCloseTo(BASE + 4D, within(1.0E-6D));
  }

  @Test
  void theBonusScalesWithTheLevelAndCaps() {
    learn(3);
    holding(sword());
    charge(40);
    double levelThree = hit(AgilityMob.at(bench, "pig", 1.5D, 0.5D)).damage();

    FakeItem rich = sword().enchant("looting", 3).enchant("knockback", 2).enchant("mending", 1).enchant("fire_aspect", 2);
    holding(rich);
    charge(40);
    double rich3 = hit(AgilityMob.at(bench, "pig", 2.5D, 0.5D)).damage();

    bench.kit.learn("agility", "enchanting", AbilitySlot.SECOND, 1);
    charge(60);
    double rich1 = hit(AgilityMob.at(bench, "pig", 3.5D, 0.5D)).damage();

    assertThat(levelThree).isCloseTo(BASE + 8D, within(1.0E-6D));
    assertThat(rich3).isCloseTo(BASE + 16D, within(1.0E-6D));
    assertThat(rich1).isCloseTo(BASE + 8D, within(1.0E-6D));
  }

  @Test
  void raisedLevelsLastOneHitAndNeverChangeTheItem() {
    learn(2);
    FakeItem blade = sword().enchant("fire_aspect", 2).enchant("smite", 1);
    holding(blade);
    Map<Id, Integer> before = Map.copyOf(blade.enchantments());
    charge(50);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 1.5D, 0.5D);

    EntityDamageByEntityEvent first = hit(zombie);
    EntityDamageByEntityEvent second = hit(AgilityMob.at(bench, "zombie", 2.5D, 0.5D));

    assertThat(zombie.fireTicks()).isEqualTo(4 * 80);
    assertThat(first.damage()).isGreaterThan(BASE + 0.75D * 10D);
    assertThat(second.damage()).isEqualTo(BASE);
    assertThat(blade.enchantments()).isEqualTo(before);
  }

  @Test
  void theChargeBuildsOnlyAtTopSpeed() {
    learn(3);
    holding(sword());
    bench.player.setSprinting(true);
    AgilityParents.move(bench);
    bench.advance(80);
    AgilityParents.move(bench);

    assertThat(hit(AgilityMob.at(bench, "pig", 1.5D, 0.5D)).damage()).isEqualTo(BASE);
  }

  @Test
  void theChargeFadesAfterStopping() {
    learn(3);
    holding(sword());
    charge(40);
    bench.player.setSprinting(false);
    AgilityParents.move(bench);
    bench.advance(25);

    assertThat(hit(AgilityMob.at(bench, "pig", 1.5D, 0.5D)).damage()).isEqualTo(BASE);
  }

  @Test
  void anUnenchantedWeaponGetsNothing() {
    learn(3);
    holding(FakeItem.of("diamond_sword"));
    charge(40);

    assertThat(hit(AgilityMob.at(bench, "pig", 1.5D, 0.5D)).damage()).isEqualTo(BASE);
  }

  @Test
  void aPlayerTargetTakesHalfTheBonusAndNoRaisedLevels() {
    learn(1);
    holding(sword().enchant("fire_aspect", 2));
    charge(60);
    FakePlayer rival = bench.platform.player("Rival", 1.5D, SignatureBench.Y, 0.5D);

    EntityDamageByEntityEvent e = hit(rival);

    assertThat(e.damage()).isCloseTo(BASE + 0.5D * 0.5D * 10D, within(1.0E-6D));
    assertThat(rival.fireTicks()).isLessThanOrEqualTo(2 * 80);
  }

  /** Sharpness 5 and Unbreaking 3: eight enchantment levels. */
  private static FakeItem sword() {
    return FakeItem.of("diamond_sword").enchant("sharpness", 5).enchant("unbreaking", 3);
  }

  private void holding(FakeItem weapon) {
    bench.player.holding(weapon);
  }

  /** Runs at Slipstream's top speed for {@code ticks}, the time the level needs to gather the runes. */
  private void charge(int ticks) {
    AgilityParents.topSpeed(bench);
    AgilityParents.move(bench);
    bench.advance(ticks);
    AgilityParents.move(bench);
  }

  private EntityDamageByEntityEvent hit(LivingRef target) {
    return bench.adapt.post(new EntityDamageByEntityEvent(target, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), BASE, false, FinalDamage.IDENTITY));
  }

  private void learn(int level) {
    bench.ability("agility", "enchanting", AbilitySlot.SECOND, level);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
  }
}
