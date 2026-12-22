package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.mutation.pairs.PairCooldowns;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Unarmed leading Swords, first ability: Catch Blade catches a disarmed sword. */
class CatchBladeTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillSwords.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private CatchBlade learn(int level) {
    bench.ability("unarmed", "swords", AbilitySlot.FIRST, level);
    return bench.handler("unarmed", "swords", AbilitySlot.FIRST, CatchBlade.class);
  }

  @Test
  void switchingToAnotherSwordDoesNotTransferTheExecution() {
    learn(3);
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.of("iron_sword"));
    zombie.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, 1F);
    moves.finish(zombie, 1);
    ItemRef caught = bench.player.inventory().mainHand().copy();
    bench.player.holding(FakeItem.of("diamond_sword"));
    double swapped = bench.kit.hit(bench.player, zombie, 10D, false).damage();
    bench.player.inventory().setMainHand(caught);
    double caughtHit = bench.kit.hit(bench.player, zombie, 10D, false).damage();
    assertThat(caughtHit).isCloseTo(swapped * 1.5D, within(0.6D));
  }

  @Test
  void theTopLevelCatchesTheSwordAndItsFirstHitExecutes() {
    learn(3);
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.of("iron_sword"));
    zombie.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, 1F);

    moves.finish(zombie, 1);

    assertThat(bench.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("iron_sword"));
    double first = bench.kit.hit(bench.player, zombie, 10D, false).damage();
    double second = bench.kit.hit(bench.player, zombie, 10D, false).damage();
    assertThat(first).isCloseTo(second * 1.5D, within(0.6D));
  }

  @Test
  void aFarmedMobsSwordIsNeverCaught() {
    learn(3);
    bench.adapt.post(new CreatureSpawnEvent(zombie, zombie.location(), CreatureSpawnEvent.Reason.SPAWNER));
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.of("iron_sword"));
    zombie.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, 1F);

    moves.finish(zombie, 1);

    assertThat(bench.player.inventory().mainHand().isEmpty()).isTrue();
  }

  @Test
  void aSwordThatWouldNotDropIsStillCaught() {
    learn(1);
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.of("golden_sword"));
    zombie.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, 0.0001F);

    moves.finish(zombie, 1);

    assertThat(bench.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("golden_sword"));
    assertThat(bench.count(Id.minecraft("golden_sword"))).isEqualTo(1);
  }

  @Test
  void aDroppedSwordIsCaughtWithoutLeavingACopyBehind() {
    learn(1);
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.of("iron_sword"));
    zombie.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, 1F);

    moves.finish(zombie, 1);

    assertThat(bench.count(Id.minecraft("iron_sword"))).isEqualTo(1);
  }

  @Test
  void aFullMainHandCatchesNothing() {
    learn(3);
    bench.player.holding(FakeItem.of("torch"));
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.of("iron_sword"));
    zombie.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, 0.0001F);

    moves.finish(zombie, 1);

    assertThat(bench.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("torch"));
  }

  @Test
  void aShieldIsNotCaught() {
    learn(3);
    zombie.setEquipment(EquipmentSlot.OFF_HAND, FakeItem.of("shield"));
    zombie.setEquipmentDropChance(EquipmentSlot.OFF_HAND, 1F);

    moves.finish(zombie, 1);

    assertThat(bench.player.inventory().mainHand().isEmpty()).isTrue();
  }

  @Test
  void theCatchRestsForItsCooldown() throws ReflectiveOperationException {
    assertThat(secondFinisherCatches(30_000L)).isFalse();
  }

  @Test
  void withNoCooldownTheSecondFinisherCatchesAgain() throws ReflectiveOperationException {
    assertThat(secondFinisherCatches(0L)).isTrue();
  }

  private boolean secondFinisherCatches(long cooldownMillis) throws ReflectiveOperationException {
    PairCooldowns.set(learn(1), cooldownMillis);
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.of("iron_sword"));
    zombie.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, 0.0001F);
    moves.finish(zombie, 1);
    bench.player.holding(FakeItem.empty());
    UnbrokenCombo combo = bench.upgrade("unarmed", UnbrokenCombo.class, 1);
    Field finisherCooldown = UnbrokenCombo.class.getDeclaredField("finisherCooldown");
    finisherCooldown.setAccessible(true);
    ((Cooldowns) finisherCooldown.get(combo)).clear(bench.player.uuid());
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.of("iron_sword"));

    moves.finish(zombie, 1);

    return !bench.player.inventory().mainHand().isEmpty();
  }
}
