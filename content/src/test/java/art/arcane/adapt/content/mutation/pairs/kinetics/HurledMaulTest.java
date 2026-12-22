package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.MaceSmash;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.InventoryMoveItemEvent;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeInventory;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Axes, first ability: Hurled Maul. */
class HurledMaulTest {
  private static final int Y = SignatureBench.Y;
  private static final int FLIGHT = 40;

  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "axes", SkillAxes.class);
    k.holdMace();
    k.bench.player.setSprinting(true);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void aSprintThrowSmashesTheCreatureItLandsOnAndComesBackUnlocked() {
    k.learn(AbilitySlot.FIRST, 1, HurledMaul.class);
    FakeLiving zombie = k.zombie(0.5D, 6.5D);

    hurl();
    assertThat(MaulLock.tagged(k.bench.player.inventory().mainHand())).isTrue();
    k.bench.advance(FLIGHT);

    assertThat(zombie.damageTaken()).isGreaterThan(MaceSmash.MACE_DAMAGE * 0.7D - 1.0E-9D);
    assertThat(zombie.velocity().y()).isGreaterThan(0D);
    assertThat(MaulLock.tagged(k.bench.player.inventory().mainHand())).isFalse();
  }

  @Test
  void aHigherLevelSharesMoreOfTheSmash() {
    double low = throwAtLevel(1);
    k.close();
    k = new KineticsBench(data.resolve("top"), "axes", SkillAxes.class);
    k.holdMace();
    k.bench.player.setSprinting(true);
    double high = throwAtLevel(3);

    assertThat(low).isPositive();
    assertThat(high).isGreaterThan(low * 1.3D);
  }

  private double throwAtLevel(int level) {
    k.learn(AbilitySlot.FIRST, level, HurledMaul.class);
    FakeLiving zombie = k.zombie(0.5D, 6.5D);
    hurl();
    k.bench.advance(FLIGHT);
    return zombie.damageTaken();
  }

  @Test
  void aThrowOffASixtyBlockCliffCountsAtMostTenBlocks() {
    k.learn(AbilitySlot.FIRST, 3, HurledMaul.class);
    k.bench.player.moveTo(new Loc(k.bench.world, 0.5D, Y + 60D, 0.5D, 0F, 90F));
    k.bench.player.setOnGround(false);
    FakeLiving zombie = k.zombie(0.5D, 0.5D);
    ItemRef mace = k.bench.player.inventory().mainHand().copy();

    hurl();
    k.bench.advance(FLIGHT + 20);

    assertThat(zombie.damageTaken()).isCloseTo(MaceSmash.damageFor(mace, 10D, zombie), within(1.0E-6D));
  }

  @Test
  void aPlayerTakesAtMostSixtyPercentOfTheImpact() {
    k.learn(AbilitySlot.FIRST, 3, HurledMaul.class);
    FakeLiving zombie = k.zombie(0.5D, 6.5D);
    FakePlayer rival = k.bench.platform.player("Rival", 1.5D, Y, 6.5D);

    hurl();
    k.bench.advance(FLIGHT);

    assertThat(zombie.damageTaken()).isPositive();
    assertThat(rival.damageTaken()).isCloseTo(zombie.damageTaken() * 0.6D, within(1.0E-6D));
  }

  @Test
  void theImpactCarriesNoWindBurstLaunch() {
    k.learn(AbilitySlot.FIRST, 3, HurledMaul.class);
    k.bench.player.inventory().mainHand().setEnchantment(Id.minecraft("wind_burst"), 3);
    k.bench.player.holding(k.bench.player.inventory().mainHand());
    FakeLiving zombie = k.zombie(0.5D, 6.5D);

    hurl();
    k.bench.advance(FLIGHT);

    assertThat(zombie.damageTaken()).isPositive();
    assertThat(k.bench.player.velocity().y()).isLessThanOrEqualTo(0D);
  }

  @Test
  void aWalkingPlayerOnTheGroundDoesNotThrow() {
    k.learn(AbilitySlot.FIRST, 3, HurledMaul.class);
    k.bench.player.setSprinting(false);
    k.bench.player.setOnGround(true);
    FakeLiving zombie = k.zombie(0.5D, 6.5D);

    hurl();
    k.bench.advance(FLIGHT);

    assertThat(MaulLock.tagged(k.bench.player.inventory().mainHand())).isFalse();
    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void theLockedSlotCannotSwingOrBeMoved() {
    k.learn(AbilitySlot.FIRST, 1, HurledMaul.class);
    FakeLiving zombie = k.zombie(0.5D, 30D);
    k.bench.player.moveTo(new Loc(k.bench.world, 0.5D, Y, 0.5D, 0F, -60F));
    hurl();

    EntityDamageByEntityEvent swing = k.bench.adapt.post(new EntityDamageByEntityEvent(zombie, k.bench.player,
        k.bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), 6D, false,
        FinalDamage.IDENTITY));
    InventoryClickEvent click = k.bench.adapt.post(new InventoryClickEvent(k.bench.player, InventoryKind.SHULKER_BOX,
        InventoryKind.PLAYER, 0, 27, SlotKind.QUICKBAR, ClickKind.SHIFT_LEFT, InventoryAction.PICKUP_ALL, -1,
        k.bench.player.inventory().mainHand(), null));

    assertThat(swing.isCancelled()).isTrue();
    assertThat(click.isCancelled()).isTrue();
  }

  @Test
  void deathMidFlightDropsAnUnlockedMace() {
    k.learn(AbilitySlot.FIRST, 1, HurledMaul.class);
    k.bench.player.moveTo(new Loc(k.bench.world, 0.5D, Y, 0.5D, 0F, -60F));
    hurl();
    List<ItemRef> drops = new ArrayList<>(List.of(k.bench.player.inventory().mainHand().copy()));
    assertThat(MaulLock.tagged(drops.get(0))).isTrue();

    PlayerDeathEvent death = k.bench.adapt.post(new PlayerDeathEvent(k.bench.player, null, null, null,
        DamageCause.ENTITY_ATTACK, drops, 0, false, false, 0, 0, 0));

    assertThat(death.drops()).hasSize(1);
    assertThat(MaulLock.tagged(death.drops().get(0))).isFalse();
    assertThat(death.drops().get(0).type()).isEqualTo(Id.minecraft("mace"));
  }

  @Test
  void aRelogDuringFlightReturnsAnUnlockedMace() {
    k.learn(AbilitySlot.FIRST, 1, HurledMaul.class);
    k.bench.player.moveTo(new Loc(k.bench.world, 0.5D, Y, 0.5D, 0F, -60F));
    hurl();
    assertThat(MaulLock.tagged(k.bench.player.inventory().mainHand())).isTrue();

    k.bench.adapt.post(new PlayerQuitEvent(k.bench.player));

    assertThat(MaulLock.tagged(k.bench.player.inventory().mainHand())).isFalse();
  }

  @Test
  void aDeadLockFromARestartComesOffOnJoin() {
    k.learn(AbilitySlot.FIRST, 1, HurledMaul.class);
    k.bench.player.holding(MaulLock.lock(k.bench.player.inventory().mainHand(), "gone"));

    k.bench.adapt.post(new PlayerJoinEvent(k.bench.player));

    assertThat(MaulLock.tagged(k.bench.player.inventory().mainHand())).isFalse();
  }

  @Test
  void aHopperNeverCarriesALockAndClearLeavesNone() {
    k.learn(AbilitySlot.FIRST, 1, HurledMaul.class);
    FakeInventory shulker = new FakeInventory();
    ItemRef tagged = MaulLock.lock(k.bench.player.inventory().mainHand(), "gone");
    shulker.setItem(0, tagged);

    InventoryMoveItemEvent move = k.bench.adapt.post(new InventoryMoveItemEvent(shulker, InventoryKind.SHULKER_BOX, null,
        new FakeInventory(), InventoryKind.HOPPER, null, tagged.copy(), true));

    assertThat(move.isCancelled()).isTrue();
    assertThat(MaulLock.tagged(shulker.item(0))).isFalse();

    k.bench.player.moveTo(new Loc(k.bench.world, 0.5D, Y, 0.5D, 0F, -60F));
    hurl();
    int slot = k.bench.player.inventory().heldSlot();
    k.bench.player.inventory().clear(slot);
    k.bench.advance(200);
    for (ItemRef item : k.bench.player.inventory().contents()) {
      assertThat(MaulLock.tagged(item)).isFalse();
    }
  }

  @Test
  void theCountedDropIsCappedAndNeverNegative() {
    assertThat(HurledMaul.countedDrop(Y + 61D, Y, 10D)).isEqualTo(10D);
    assertThat(HurledMaul.countedDrop(Y, Y + 3D, 10D)).isZero();
    assertThat(HurledMaul.launchSpeed(16D, 0.05D)).isCloseTo(Math.sqrt(0.8D), within(1.0E-9D));
  }

  private void hurl() {
    k.bench.adapt.post(new PlayerInteractEvent(k.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        k.bench.player.inventory().mainHand(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }
}
