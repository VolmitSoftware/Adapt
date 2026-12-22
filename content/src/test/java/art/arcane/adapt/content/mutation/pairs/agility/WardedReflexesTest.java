package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.player.Experience;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Agility leading Enchanting, third ability: Warded Reflexes sidesteps melee blows while moving fast. */
class WardedReflexesTest {
  private static final int BLOWS = 1_000;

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
  void aSprintingPlayerSidestepsAtTheComputedChance() {
    learn(1);
    ward(2);
    bench.player.setSprinting(true);

    int dodged = dodged(AgilityMob.at(bench, "vindicator", 1.5D, 0.5D));

    assertThat(dodged).isBetween(110, 210);
  }

  @Test
  void theChanceCapsAndAHigherLevelRaisesTheCap() {
    learn(1);
    ward(4);
    bench.player.setSprinting(true);
    int levelOne = dodged(AgilityMob.at(bench, "vindicator", 1.5D, 0.5D));

    bench.kit.learn("agility", "enchanting", AbilitySlot.THIRD, 3);
    int levelThree = dodged(AgilityMob.at(bench, "vindicator", 2.5D, 0.5D));

    assertThat(levelOne).isBetween(250, 350);
    assertThat(levelThree).isBetween(440, 560);
  }

  @Test
  void aStandingPlayerDoesNotSidestep() {
    learn(3);
    ward(4);
    bench.player.setSprinting(false);

    assertThat(dodged(AgilityMob.at(bench, "vindicator", 1.5D, 0.5D))).isZero();
  }

  @Test
  void theCapIsHalvedAgainstPlayers() {
    learn(3);
    ward(4);
    bench.player.setSprinting(true);
    FakePlayer rival = bench.platform.player("Rival", 1.5D, SignatureBench.Y, 0.5D);

    assertThat(dodged(rival)).isBetween(190, 310);
  }

  @Test
  void dodgesPayNoExperience() {
    learn(3);
    ward(4);
    bench.player.setSprinting(true);
    Experience.setPoints(bench.player, 10);

    int dodged = dodged(AgilityMob.at(bench, "vindicator", 1.5D, 0.5D));

    assertThat(dodged).isPositive();
    assertThat(bench.world.experience()).isEmpty();
    assertThat(Experience.points(bench.player)).isEqualTo(10);
  }

  @Test
  void aBlowAnotherPluginCancelledIsNoDodge() {
    learn(3);
    ward(4);
    bench.player.setSprinting(true);
    bench.adapt.bus().register(bench, EntityDamageByEntityEvent.class, EventPriority.NORMAL,
        (EntityDamageByEntityEvent e) -> e.setCancelled(true));
    bench.player.setVelocity(Vec3.ZERO);

    dodged(AgilityMob.at(bench, "vindicator", 1.5D, 0.5D));

    assertThat(bench.player.velocity()).isEqualTo(Vec3.ZERO);
  }

  private int dodged(EntityRef attacker) {
    int dodged = 0;
    for (int blow = 0; blow < BLOWS; blow++) {
      dodged += AgilityParents.struck(bench, attacker).isCancelled() ? 1 : 0;
    }
    return dodged;
  }

  /** {@code pieces} armor pieces, each with Protection 2 and Projectile Protection 2. */
  private void ward(int pieces) {
    EquipmentSlot[] slots = {EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};
    String[] items = {"iron_boots", "iron_leggings", "iron_chestplate", "iron_helmet"};
    for (int i = 0; i < pieces; i++) {
      bench.player.inventory().setArmor(slots[i], FakeItem.of(items[i]).enchant("protection", 2)
          .enchant("projectile_protection", 2));
    }
  }

  private void learn(int level) {
    bench.ability("agility", "enchanting", AbilitySlot.THIRD, level);
  }
}
