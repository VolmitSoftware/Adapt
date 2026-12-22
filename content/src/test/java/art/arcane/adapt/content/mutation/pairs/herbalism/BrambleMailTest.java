package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Herbalism leading Enchanting, third ability: Bramble Mail throws a share of absorbed melee back at the attacker. */
class BrambleMailTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeItem chest;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillEnchanting.class));
    bench.kit.mutate("herbalism", "enchanting");
    bench.upgrade("herbalism", IronStomach.class, 1);
    bench.player.setFoodLevel(20);
    bench.player.setSaturation(5F);
    chest = FakeItem.tool("iron_chestplate", 240).enchant("thorns", 2);
    bench.player.setEquipment(EquipmentSlot.CHEST, chest);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private BrambleMail learn(int level) {
    bench.kit.learn("herbalism", "enchanting", AbilitySlot.THIRD, level);
    return bench.handler("herbalism", "enchanting", AbilitySlot.THIRD, BrambleMail.class);
  }

  private FakeLiving zombie() {
    FakeLiving zombie = bench.world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(bench.world, 1D, SignatureBench.Y, 1D)));
    zombie.trait(EntityTrait.MONSTER);
    zombie.setHealth(20D);
    bench.platform.host().track(zombie);
    return zombie;
  }

  private EntityDamageByEntityEvent strike(FakeLiving attacker, DamageCause cause, double damage) {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, attacker, attacker, cause,
        Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }

  private static double absorbed(EntityDamageByEntityEvent hit, double incoming) {
    return incoming - hit.damage();
  }

  @Test
  void aMeleeHitThrowsAShareOfWhatTheStomachTookPlusOnePerThornsLevel() {
    BrambleMail mail = learn(1);
    FakeLiving zombie = zombie();
    try (HerbalismCueSpy cues = new HerbalismCueSpy()) {
      EntityDamageByEntityEvent hit = strike(zombie, DamageCause.ENTITY_ATTACK, 6D);

      double expected = absorbed(hit, 6D) * mail.getConfig().shareByLevel[0] + 2D;
      assertThat(absorbed(hit, 6D)).isGreaterThan(0D);
      assertThat(zombie.health()).isCloseTo(20D - expected, within(0.01D));
      assertThat(cues.sent(BrambleMail.CUE)).isTrue();
    }
  }

  @Test
  void aHigherLevelThrowsMoreBack() {
    BrambleMail mail = learn(3);
    FakeLiving zombie = zombie();

    EntityDamageByEntityEvent hit = strike(zombie, DamageCause.ENTITY_ATTACK, 6D);

    double expected = absorbed(hit, 6D) * mail.getConfig().shareByLevel[2] + 2D;
    assertThat(zombie.health()).isCloseTo(20D - expected, within(0.01D));
    assertThat(mail.getConfig().shareByLevel[2]).isGreaterThan(mail.getConfig().shareByLevel[0]);
  }

  @Test
  void withoutAThornsPieceNothingComesBack() {
    learn(3);
    bench.player.setEquipment(EquipmentSlot.CHEST, FakeItem.tool("iron_chestplate", 240));
    FakeLiving zombie = zombie();

    strike(zombie, DamageCause.ENTITY_ATTACK, 6D);

    assertThat(zombie.health()).isEqualTo(20D);
  }

  @Test
  void theThrownDamageIsCapped() {
    BrambleMail mail = learn(3);
    mail.getConfig().cap = 1D;
    FakeLiving zombie = zombie();

    strike(zombie, DamageCause.ENTITY_ATTACK, 6D);

    assertThat(zombie.health()).isCloseTo(19D, within(0.01D));
  }

  @Test
  void projectilesAreNotReflected() {
    learn(3);
    FakeLiving zombie = zombie();

    strike(zombie, DamageCause.PROJECTILE, 6D);

    assertThat(zombie.health()).isEqualTo(20D);
  }

  @Test
  void theSameAttackerIsHitBackOnceInTheSpacingWindow() {
    BrambleMail mail = learn(1);
    mail.getConfig().perAttackerMillis = 60_000L;
    FakeLiving zombie = zombie();

    strike(zombie, DamageCause.ENTITY_ATTACK, 6D);
    double afterFirst = zombie.health();
    strike(zombie, DamageCause.ENTITY_ATTACK, 6D);

    assertThat(afterFirst).isLessThan(20D);
    assertThat(zombie.health()).isEqualTo(afterFirst);
  }

  @Test
  void theArmourLosesNoDurability() {
    learn(3);
    FakeLiving zombie = zombie();

    strike(zombie, DamageCause.ENTITY_ATTACK, 6D);

    assertThat(zombie.health()).isLessThan(20D);
    assertThat(bench.player.inventory().armor(EquipmentSlot.CHEST).damage()).isZero();
  }
}
