package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Enchanting, second ability: Runic Riposte fires the weapon's enchantments at every blocked attacker. */
class RunicRiposteTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "enchanting", SkillEnchanting.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aBlockedHitAnswersWithSharpnessFiveForThree() {
    shield.ability(AbilitySlot.SECOND, 1, RunicRiposte.class);
    wield(FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 5));
    FakeLiving zombie = shield.zombie(0.5D, 2D);

    shield.blocked(zombie, 4D);

    assertThat(20D - zombie.health()).isCloseTo(3D, within(1.0E-6D));
  }

  @Test
  void higherLevelsMultiplyTheBonus() {
    shield.ability(AbilitySlot.SECOND, 2, RunicRiposte.class);
    wield(FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 5));
    FakeLiving zombie = shield.zombie(0.5D, 2D);
    shield.blocked(zombie, 4D);
    assertThat(20D - zombie.health()).isCloseTo(4.5D, within(1.0E-6D));

    shield.bench.kit.learn("blocking", "enchanting", AbilitySlot.SECOND, 3);
    FakeLiving second = shield.zombie(0.5D, 2D);
    shield.blocked(second, 4D);
    assertThat(20D - second.health()).isCloseTo(6D, within(1.0E-6D));
  }

  @Test
  void aParryAnswersToo() {
    shield.ability(AbilitySlot.SECOND, 1, RunicRiposte.class);
    wield(FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 5));
    FakeLiving zombie = shield.zombie(0.5D, 2D);

    shield.parry(zombie);

    assertThat(20D - zombie.health()).isCloseTo(3D, within(1.0E-6D));
  }

  @Test
  void smiteHitsAZombieButNotASpider() {
    shield.ability(AbilitySlot.SECOND, 1, RunicRiposte.class);
    wield(FakeItem.tool("diamond_sword", 1561).enchant("smite", 2));
    FakeLiving zombie = shield.zombie(0.5D, 2D);
    FakeLiving spider = shield.bench.world.add(new FakeLiving(Id.minecraft("spider"), at(0.5D, 2D)));

    shield.blocked(zombie, 4D);
    shield.blocked(spider, 4D);

    assertThat(20D - zombie.health()).isCloseTo(5D, within(1.0E-6D));
    assertThat(spider.health()).isEqualTo(spider.maxHealth());
  }

  @Test
  void fireAspectBurnsCreaturesFourSecondsAndPlayersTwoPerLevel() {
    shield.ability(AbilitySlot.SECOND, 1, RunicRiposte.class);
    wield(FakeItem.tool("diamond_sword", 1561).enchant("fire_aspect", 2));
    FakeLiving zombie = shield.zombie(0.5D, 2D);
    FakePlayer rival = shield.bench.platform.player("Rival", 0.5D, Y, 2D);

    shield.blocked(zombie, 4D);
    shield.blocked(rival, 4D);

    assertThat(zombie.fireTicks()).isEqualTo(160);
    assertThat(rival.fireTicks()).isEqualTo(80);
  }

  @Test
  void knockbackShovesThreeBlocksAPerLevel() {
    shield.ability(AbilitySlot.SECOND, 1, RunicRiposte.class);
    wield(FakeItem.tool("diamond_sword", 1561).enchant("knockback", 1));
    FakeLiving one = shield.zombie(0.5D, 2D);
    shield.blocked(one, 4D);

    wield(FakeItem.tool("diamond_sword", 1561).enchant("knockback", 2));
    FakeLiving two = shield.zombie(0.5D, 2D);
    shield.blocked(two, 4D);

    assertThat(one.velocity().z()).isCloseTo(0.6D, within(1.0E-6D));
    assertThat(two.velocity().z()).isCloseTo(1.2D, within(1.0E-6D));
    assertThat(two.velocity().y()).isGreaterThan(0D);
  }

  @Test
  void aPlainSwordDoesNothing() {
    shield.ability(AbilitySlot.SECOND, 3, RunicRiposte.class);
    wield(FakeItem.tool("diamond_sword", 1561).enchant("unbreaking", 3).enchant("looting", 3));
    FakeLiving zombie = shield.zombie(0.5D, 2D);

    shield.blocked(zombie, 4D);

    assertThat(zombie.health()).isEqualTo(20D);
    assertThat(zombie.fireTicks()).isZero();
  }

  @Test
  void aBlockedArrowAnswersNothing() {
    shield.ability(AbilitySlot.SECOND, 3, RunicRiposte.class);
    wield(FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 5).enchant("fire_aspect", 2));
    FakeLiving skeleton = shield.bench.world.add(new FakeLiving(Id.minecraft("skeleton"), at(0.5D, 6D)));
    FakeProjectile arrow = shield.bench.world.add(new FakeProjectile(Id.minecraft("arrow"), at(0.5D, 1.5D)));
    arrow.setShooter(skeleton);
    shield.shield();
    shield.bench.player.setBlocking(true);

    BridgedPost.post(shield.bench.adapt.bus(), () -> new EntityDamageByEntityEvent(shield.bench.player, arrow, skeleton,
        DamageCause.PROJECTILE, Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY, (double base) -> base));

    assertThat(skeleton.health()).isEqualTo(skeleton.maxHealth());
    assertThat(skeleton.fireTicks()).isZero();
  }

  @Test
  void aSoulforgedSharpnessSixCountsAsSix() {
    shield.ability(AbilitySlot.SECOND, 1, RunicRiposte.class);
    wield(FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 6));
    FakeLiving zombie = shield.zombie(0.5D, 2D);

    shield.blocked(zombie, 4D);

    assertThat(20D - zombie.health()).isCloseTo(3.5D, within(1.0E-6D));
  }

  @Test
  void playersTakeHalfTheEnchantmentDamage() {
    shield.ability(AbilitySlot.SECOND, 1, RunicRiposte.class);
    wield(FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 5));
    FakePlayer rival = shield.bench.platform.player("Rival", 0.5D, Y, 2D);
    double before = rival.health();

    shield.blocked(rival, 4D);

    assertThat(before - rival.health()).isCloseTo(1.5D, within(1.0E-6D));
  }

  @Test
  void densityAddsFlatDamageAgainstArmoredCreaturesOnly() {
    shield.ability(AbilitySlot.SECOND, 1, RunicRiposte.class);
    wield(FakeItem.tool("mace", 500).enchant("density", 2));
    FakeLiving armored = shield.zombie(0.5D, 2D);
    armored.setAttributeBase(Attributes.ARMOR, 6D);
    FakeLiving bare = shield.zombie(0.5D, 2D);
    bare.setAttributeBase(Attributes.ARMOR, 0D);

    shield.blocked(armored, 4D);
    shield.blocked(bare, 4D);

    assertThat(20D - armored.health()).isCloseTo(2D, within(1.0E-6D));
    assertThat(bare.health()).isEqualTo(20D);
  }

  private void wield(FakeItem weapon) {
    shield.bench.player.inventory().setMainHand(weapon);
  }

  private Loc at(double x, double z) {
    return new Loc(shield.bench.world, x, Y, z);
  }
}
