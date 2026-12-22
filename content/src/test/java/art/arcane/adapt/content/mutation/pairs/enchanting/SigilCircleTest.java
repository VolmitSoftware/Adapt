package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.player.PlayerStopUsingItemEvent;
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

/** Enchanting leading Blocking, third ability: Sigil Circle cuts hits that reach the sides and back of a raised shield. */
class SigilCircleTest {
  private static final double FRONT = 2.5D;
  private static final double BEHIND = -2.5D;
  private static final Id PROTECTION = Id.minecraft("protection");
  private static final List<EquipmentSlot> ARMOR = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET);

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillBlocking.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private SigilCircle learn(int level) {
    bench.ability("enchanting", "blocking", AbilitySlot.THIRD, level);
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    bench.player.setBlocking(true);
    return bench.handler("enchanting", "blocking", AbilitySlot.THIRD, SigilCircle.class);
  }

  private void wear(int protectionPerPiece) {
    for (EquipmentSlot slot : ARMOR) {
      bench.player.setEquipment(slot, FakeItem.of("iron_chestplate").enchant("protection", protectionPerPiece));
    }
  }

  private TestMob mob(double z) {
    return TestMob.spawn(bench.platform, "zombie", 0.5D, 0.5D + z);
  }

  private FakePlayer rival(double z) {
    return bench.platform.player("Rival", 0.5D, SignatureBench.Y, 0.5D + z);
  }

  private double hit(art.arcane.adapt.platform.entity.LivingRef attacker) {
    return Moves.hit(bench, attacker, bench.player, 10D).damage();
  }

  @Test
  void aFlankHitIsCutByTheBaseAndArmorProtection() {
    learn(1);
    wear(1);

    assertThat(hit(mob(BEHIND))).isCloseTo(10D * (1D - (0.2D + 4 * 0.02D)), within(1.0E-9D));
  }

  @Test
  void aFrontHitIsUntouched() {
    learn(1);
    wear(4);

    assertThat(hit(mob(FRONT))).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void aLoweredShieldKeepsNoCircle() {
    learn(1);
    bench.player.setBlocking(false);

    assertThat(hit(mob(BEHIND))).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void theMobCapRisesWithTheLevel() {
    learn(1);
    wear(10);
    assertThat(hit(mob(BEHIND))).isCloseTo(5D, within(1.0E-9D));
    bench.kit.learn("enchanting", "blocking", AbilitySlot.THIRD, 3);
    assertThat(hit(mob(BEHIND))).isCloseTo(3D, within(1.0E-9D));
  }

  @Test
  void aPlayerHitIsCutByAtMostThirtyPercent() {
    learn(3);
    wear(10);

    assertThat(hit(rival(BEHIND))).isCloseTo(7D, within(1.0E-9D));
  }

  @Test
  void theCircleBreaksAfterFourPlayerHitsAndReformsWhenTheShieldIsRaisedAgain() {
    SigilCircle circle = learn(1);
    circle.getConfig().reformMillis = 0L;
    FakePlayer rival = rival(BEHIND);

    for (int hit = 0; hit < 4; hit++) {
      assertThat(hit(rival)).isLessThan(10D);
    }
    assertThat(hit(rival)).isCloseTo(10D, within(1.0E-9D));

    bench.adapt.post(new PlayerStopUsingItemEvent(bench.player, bench.player.inventory().offHand(), 20));

    assertThat(hit(rival)).isLessThan(10D);
  }

  @Test
  void aBrokenCircleStaysDownBeforeTheReformTimeIsUp() {
    SigilCircle circle = learn(1);
    FakePlayer rival = rival(BEHIND);
    for (int hit = 0; hit < 4; hit++) {
      hit(rival);
    }

    bench.adapt.post(new PlayerStopUsingItemEvent(bench.player, bench.player.inventory().offHand(), 20));

    assertThat(circle.getConfig().reformMillis).isEqualTo(8_000L);
    assertThat(hit(rival)).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void mobHitsNeverBreakTheCircle() {
    learn(1);
    TestMob zombie = mob(BEHIND);

    for (int hit = 0; hit < 8; hit++) {
      assertThat(hit(zombie)).isLessThan(10D);
    }
  }

  @Test
  void theCircleAndRuneShieldTogetherStayUnderTheCap() {
    learn(1);
    bench.kit.learn("enchanting", "blocking", AbilitySlot.FIRST, 1);
    FakeItem shield = FakeItem.tool("shield", 336);
    shield.setEnchantment(PROTECTION, 5);
    bench.player.inventory().setOffHand(shield);
    wear(5);

    assertThat(hit(mob(BEHIND))).isCloseTo(5D, within(1.0E-9D));
  }
}
