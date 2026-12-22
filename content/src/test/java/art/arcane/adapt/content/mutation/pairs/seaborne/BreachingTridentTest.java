package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Seaborne leading Axes, first ability: Breaching Trident strips armor with thrown tridents and an axe hit spends it. */
class BreachingTridentTest {
  private static final Id SHIELD = Id.minecraft("shield");

  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillAxes.class, "axes");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void eachThrowLaysTwoStacks() {
    sea.ability(AbilitySlot.FIRST, 3, BreachingTrident.class);
    FakeLiving zombie = armored();

    sea.tridentHit(sea.throwTrident(), zombie, 4D);

    assertThat(zombie.attributeValue(Attributes.ARMOR)).isEqualTo(6D);
    assertThat(zombie.attributeValue(Attributes.ARMOR_TOUGHNESS)).isEqualTo(-2D);
  }

  @Test
  void theStackCapGrowsWithTheLevel() {
    sea.ability(AbilitySlot.FIRST, 1, BreachingTrident.class);
    FakeLiving first = armored();
    for (int hit = 0; hit < 4; hit++) {
      sea.tridentHit(sea.throwTrident(), first, 4D);
    }
    assertThat(first.attributeValue(Attributes.ARMOR)).isEqualTo(6D);

    sea.close();
    start();
    sea.ability(AbilitySlot.FIRST, 2, BreachingTrident.class);
    FakeLiving second = armored();
    for (int hit = 0; hit < 4; hit++) {
      sea.tridentHit(sea.throwTrident(), second, 4D);
    }
    assertThat(second.attributeValue(Attributes.ARMOR)).isEqualTo(4D);

    sea.close();
    start();
    sea.ability(AbilitySlot.FIRST, 3, BreachingTrident.class);
    FakeLiving third = armored();
    for (int hit = 0; hit < 4; hit++) {
      sea.tridentHit(sea.throwTrident(), third, 4D);
    }
    assertThat(third.attributeValue(Attributes.ARMOR)).isEqualTo(2D);
  }

  @Test
  void anAxeHitSpendsTheStacksForBonusDamageOnce() {
    sea.ability(AbilitySlot.FIRST, 1, BreachingTrident.class);
    FakeLiving zombie = armored();
    sea.tridentHit(sea.throwTrident(), zombie, 4D);
    sea.bench.player.inventory().setMainHand(FakeItem.tool("iron_axe", 250));

    double first = sea.punch(zombie, 5D).damage();
    double second = sea.punch(zombie, 5D).damage();

    assertThat(first).isCloseTo(5D + 2D * 2D, within(1.0E-9D));
    assertThat(second).isCloseTo(5D, within(1.0E-9D));
    assertThat(zombie.attributeValue(Attributes.ARMOR)).isEqualTo(10D);
  }

  @Test
  void anAxeCanLaunchOnItsOwnTridentMarkWithoutTheAxesMasterwork() {
    sea.ability(AbilitySlot.FIRST, 1, BreachingTrident.class);
    FakeLiving marked = armored();
    FakeLiving plain = armored();
    sea.tridentHit(sea.throwTrident(), marked, 4D);
    sea.bench.player.inventory().setMainHand(FakeItem.tool("iron_axe", 250));
    sea.punch(plain, 5D);
    sea.bench.advance(2);
    assertThat(plain.velocity().y()).isZero();
    sea.punch(marked, 5D);
    sea.bench.advance(2);
    assertThat(marked.velocity().y()).isPositive();
    marked.setVelocity(art.arcane.adapt.platform.value.Vec3.ZERO);
    sea.punch(marked, 5D);
    sea.bench.advance(2);
    assertThat(marked.velocity().y()).isZero();
  }

  @Test
  void theBonusPerStackGrowsWithTheLevel() {
    sea.ability(AbilitySlot.FIRST, 3, BreachingTrident.class);
    FakeLiving zombie = armored();
    sea.tridentHit(sea.throwTrident(), zombie, 4D);
    sea.tridentHit(sea.throwTrident(), zombie, 4D);
    sea.bench.player.inventory().setMainHand(FakeItem.tool("iron_axe", 250));

    double damage = sea.punch(zombie, 5D).damage();

    assertThat(damage).isCloseTo(5D + 4D * 3D, within(1.0E-9D));
  }

  @Test
  void aHandOrAnotherPlayersAxeCashesNothing() {
    sea.ability(AbilitySlot.FIRST, 1, BreachingTrident.class);
    FakeLiving zombie = armored();
    sea.tridentHit(sea.throwTrident(), zombie, 4D);

    double bare = sea.punch(zombie, 5D).damage();
    FakePlayer other = sea.bench.platform.player("Other", 2.5D, SignatureBench.Y, 0.5D);
    other.inventory().setMainHand(FakeItem.tool("iron_axe", 250));
    double stranger = sea.bench.kit.hit(other, zombie, 5D, false).damage();

    assertThat(bare).isCloseTo(5D, within(1.0E-9D));
    assertThat(stranger).isCloseTo(5D, within(1.0E-9D));
    assertThat(zombie.attributeValue(Attributes.ARMOR)).isEqualTo(6D);
  }

  @Test
  void aRaisedShieldIsDisabledForTheLevelsLength() {
    sea.ability(AbilitySlot.FIRST, 1, BreachingTrident.class);
    FakePlayer rival = shielded();

    sea.tridentHit(sea.throwTrident(), rival, 4D);

    assertThat(rival.cooldownTicks(SHIELD)).isEqualTo(40);

    sea.close();
    start();
    sea.ability(AbilitySlot.FIRST, 3, BreachingTrident.class);
    FakePlayer later = shielded();

    sea.tridentHit(sea.throwTrident(), later, 4D);

    assertThat(later.cooldownTicks(SHIELD)).isEqualTo(80);
  }

  @Test
  void withoutTheAbilityArmorStaysAndTheAxeAddsNothing() {
    sea.mutateOnly();
    FakeLiving zombie = armored();
    sea.bench.player.inventory().setMainHand(FakeItem.tool("iron_axe", 250));

    sea.tridentHit(sea.throwTrident(), zombie, 4D);
    double damage = sea.punch(zombie, 5D).damage();

    assertThat(zombie.attributeValue(Attributes.ARMOR)).isEqualTo(10D);
    assertThat(damage).isCloseTo(5D, within(1.0E-9D));
  }

  private FakeLiving armored() {
    FakeLiving zombie = sea.zombie(3D);
    zombie.setAttributeBase(Attributes.ARMOR, 10D);
    zombie.setAttributeBase(Attributes.ARMOR_TOUGHNESS, 0D);
    return zombie;
  }

  private FakePlayer shielded() {
    FakePlayer rival = sea.bench.platform.player("Rival", 3.5D, SignatureBench.Y, 0.5D);
    rival.setBlocking(true);
    return rival;
  }
}
