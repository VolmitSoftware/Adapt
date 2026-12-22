package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;

/** Swords leading Enchanting, first ability: Stolen Runes lends a foe's best enchantment level to your sword. */
class StolenRunesTest {
  private static final Id PROTECTION = Id.minecraft("protection");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillEnchanting.class));
    bench.player.holding(FakeItem.tool("iron_sword", 250));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aHitMovesOneLevelAndGivesItBackAfterTenSeconds() {
    learn(1);
    TargetingMob zombie = armored();

    bench.kit.hit(bench.player, zombie, 2D, false);

    assertThat(zombie.equipment(EquipmentSlot.CHEST).enchantmentLevel(PROTECTION)).isEqualTo(2);
    assertThat(bench.player.inventory().mainHand().enchantmentLevel(PROTECTION)).isEqualTo(1);

    bench.advance(201);

    assertThat(zombie.equipment(EquipmentSlot.CHEST).enchantmentLevel(PROTECTION)).isEqualTo(3);
    assertThat(bench.player.inventory().mainHand().enchantmentLevel(PROTECTION)).isZero();
  }

  @Test
  void theTopLevelKeepsTheLoanForTenSeconds() {
    learn(3);
    TargetingMob zombie = armored();

    bench.kit.hit(bench.player, zombie, 2D, false);
    bench.advance(201);

    assertThat(bench.player.inventory().mainHand().enchantmentLevel(PROTECTION)).isEqualTo(1);
  }

  @Test
  void aSecondHitWhileTheSwordCarriesALoanTakesNothingMore() {
    learn(1);
    TargetingMob zombie = armored();

    bench.kit.hit(bench.player, zombie, 2D, false);
    bench.kit.hit(bench.player, zombie, 2D, false);

    assertThat(zombie.equipment(EquipmentSlot.CHEST).enchantmentLevel(PROTECTION)).isEqualTo(2);
    assertThat(bench.player.inventory().mainHand().enchantmentLevel(PROTECTION)).isEqualTo(1);
  }

  @Test
  void aCreatureInPlainGearLosesNothing() {
    learn(3);
    TargetingMob zombie = TargetingMob.monster(bench, 1.5D, 0.5D);
    zombie.setEquipment(EquipmentSlot.CHEST, FakeItem.of("diamond_chestplate"));

    bench.kit.hit(bench.player, zombie, 2D, false);

    assertThat(bench.player.inventory().mainHand().enchantments()).isEmpty();
  }

  @Test
  void anotherPlayersGearIsNeverLowered() {
    learn(3);
    FakePlayer victim = bench.platform.player("Victim", 1.5D, SignatureBench.Y, 0.5D);
    victim.setEquipment(EquipmentSlot.CHEST, FakeItem.of("diamond_chestplate").enchant("protection", 3));

    bench.kit.hit(bench.player, victim, 2D, false);

    assertThat(victim.equipment(EquipmentSlot.CHEST).enchantmentLevel(PROTECTION)).isEqualTo(3);
    assertThat(bench.player.inventory().mainHand().enchantmentLevel(PROTECTION)).isZero();
  }

  private TargetingMob armored() {
    TargetingMob zombie = TargetingMob.monster(bench, 1.5D, 0.5D);
    zombie.setEquipment(EquipmentSlot.CHEST, FakeItem.of("diamond_chestplate").enchant("protection", 3));
    return zombie;
  }

  private void learn(int level) {
    bench.ability("swords", "enchanting", AbilitySlot.FIRST, level);
    assertThat(bench.handler("swords", "enchanting", AbilitySlot.FIRST, StolenRunes.class)).isNotNull();
  }

  @Test
  void theRuneLeavesTheStrippedPieceForTheWielderWithoutAFlight() {
    learn(1);
    TargetingMob zombie = armored();
    try (SwordsCueSpy spy = new SwordsCueSpy();
         MockedStatic<FidelityKit> fidelity = mockStatic(FidelityKit.class, CALLS_REAL_METHODS)) {
      bench.kit.hit(bench.player, zombie, 2D, false);

      List<SwordsCueSpy.Sent> sent = spy.named("stolen_runes");
      assertThat(sent).hasSize(1);
      assertThat(sent.get(0).args().entity("to", null)).isEqualTo(bench.player.uuid());
      assertThat(sent.get(0).at().y() - zombie.location().y()).isCloseTo(zombie.height() * 0.6D, within(1.0E-9D));
      assertThat(sent.get(0).fallbackParticles()).contains(Id.minecraft("enchant"));
      fidelity.verify(() -> FidelityKit.fly(any(), any(Loc.class), any(EntityRef.class)), never());
      fidelity.verify(() -> FidelityKit.fly(any(), any(Loc.class), any(Loc.class)), never());
    }
  }

  @Test
  void eachSlotHasItsOwnHeightOnTheSideFacingTheWielder() {
    TargetingMob zombie = armored();
    Loc wielder = zombie.location().add(0D, 0D, -3D);
    double height = zombie.height();

    assertThat(StolenRunes.gearPoint(zombie, EquipmentSlot.CHEST, wielder).y() - zombie.location().y()).isCloseTo(height * 0.6D, within(1.0E-9D));
    assertThat(StolenRunes.gearPoint(zombie, EquipmentSlot.LEGS, wielder).y() - zombie.location().y()).isCloseTo(height * 0.35D, within(1.0E-9D));
    assertThat(StolenRunes.gearPoint(zombie, EquipmentSlot.FEET, wielder).y() - zombie.location().y()).isCloseTo(0.1D, within(1.0E-9D));
    assertThat(StolenRunes.gearPoint(zombie, EquipmentSlot.CHEST, wielder).z()).isLessThan(zombie.location().z());
  }
}
