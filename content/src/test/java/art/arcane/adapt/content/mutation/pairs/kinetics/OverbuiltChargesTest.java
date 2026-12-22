package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.content.adaptation.crafting.CraftingStations;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Crafting, third ability: Overbuilt Charges. */
class OverbuiltChargesTest {
  private static final Id WIND_CHARGE = Id.minecraft("wind_charge");
  private static final Id BREEZE_ROD = Id.minecraft("breeze_rod");
  private static final double VANILLA_LAUNCH = 1.0D;

  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "crafting", SkillCrafting.class);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void aChargeCraftedAtTheTableCarriesTheCraftersStamp() {
    k.learn(AbilitySlot.THIRD, 1, OverbuiltCharges.class);

    ItemRef made = craft();

    assertThat(made.data().get(OverbuiltCharges.OVERBUILT_BY)).isEqualTo(k.bench.player.uuid());
    assertThat(made.amount()).isEqualTo(4);
  }

  @Test
  void theShownResultIsStampedSoABatchCarriesItToo() {
    k.learn(AbilitySlot.THIRD, 1, OverbuiltCharges.class);

    PrepareItemCraftEvent shown = k.bench.adapt.post(new PrepareItemCraftEvent(k.bench.player, List.of(FakeItem.of("breeze_rod")),
        WIND_CHARGE, CraftItemEvent.RecipeKind.SHAPED, false, charges(4)));

    assertThat(shown.result().data().get(OverbuiltCharges.OVERBUILT_BY)).isEqualTo(k.bench.player.uuid());
  }

  @Test
  void aLedgerOrWorkshopResultIsStampedAndOtherItemsAreNot() {
    k.learn(AbilitySlot.THIRD, 1, OverbuiltCharges.class);

    ItemRef charges = CraftingStations.stamp(k.bench.player, charges(4));
    ItemRef other = CraftingStations.stamp(k.bench.player, FakeItem.of("iron_ingot"));

    assertThat(charges.data().get(OverbuiltCharges.OVERBUILT_BY)).isEqualTo(k.bench.player.uuid());
    assertThat(other.data().get(OverbuiltCharges.OVERBUILT_BY)).isNull();
  }

  @Test
  void aPlayerWithoutTheAbilityCraftsPlainCharges() {
    ItemRef made = craft();

    assertThat(made.data().get(OverbuiltCharges.OVERBUILT_BY)).isNull();
  }

  @Test
  void anOverbuiltBurstAtYourFeetThrowsYouHigherThanVanilla() {
    k.learn(AbilitySlot.THIRD, 1, OverbuiltCharges.class);

    burst(ownCharge(1), 0.5D, SignatureBench.Y, 0.5D, VANILLA_LAUNCH);

    assertThat(k.bench.player.velocity().y()).isCloseTo(VANILLA_LAUNCH * Math.sqrt(1.4D), within(1.0E-6D));
  }

  @Test
  void aHigherLevelThrowsYouHigher() {
    k.learn(AbilitySlot.THIRD, 3, OverbuiltCharges.class);

    burst(ownCharge(1), 0.5D, SignatureBench.Y, 0.5D, VANILLA_LAUNCH);

    assertThat(k.bench.player.velocity().y()).isCloseTo(VANILLA_LAUNCH * Math.sqrt(2D), within(1.0E-6D));
  }

  @Test
  void aBurstMoreThanTwoBlocksAwayLeavesYourLaunchAlone() {
    k.learn(AbilitySlot.THIRD, 1, OverbuiltCharges.class);

    burst(ownCharge(1), 0.5D, SignatureBench.Y, 5.5D, VANILLA_LAUNCH);

    assertThat(k.bench.player.velocity().y()).isEqualTo(VANILLA_LAUNCH);
  }

  @Test
  void aChargeSomeoneElseCraftedLaunchesYouAsVanilla() {
    k.learn(AbilitySlot.THIRD, 3, OverbuiltCharges.class);
    FakeLiving zombie = k.zombie(0.5D, 1.5D);
    ItemRef theirs = charges(1);
    theirs.data().set(OverbuiltCharges.OVERBUILT_BY, UUID.randomUUID());

    burst(theirs, 0.5D, SignatureBench.Y, 0.5D, VANILLA_LAUNCH);

    assertThat(k.bench.player.velocity().y()).isEqualTo(VANILLA_LAUNCH);
    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void aChargeYouBoughtIsAPlainCharge() {
    k.learn(AbilitySlot.THIRD, 3, OverbuiltCharges.class);

    burst(charges(1), 0.5D, SignatureBench.Y, 0.5D, VANILLA_LAUNCH);

    assertThat(k.bench.player.velocity().y()).isEqualTo(VANILLA_LAUNCH);
  }

  @Test
  void theBurstHurtsCreaturesItCatchesForTheLevelsDamage() {
    k.learn(AbilitySlot.THIRD, 1, OverbuiltCharges.class);
    FakeLiving close = k.zombie(0.5D, 2.5D);
    FakeLiving away = k.zombie(0.5D, 9.5D);

    burst(ownCharge(1), 0.5D, SignatureBench.Y, 1.5D, VANILLA_LAUNCH);

    assertThat(close.damageTaken()).isEqualTo(3D);
    assertThat(away.damageTaken()).isZero();
  }

  @Test
  void aHigherLevelHurtsMore() {
    k.learn(AbilitySlot.THIRD, 3, OverbuiltCharges.class);
    FakeLiving close = k.zombie(0.5D, 2.5D);

    burst(ownCharge(1), 0.5D, SignatureBench.Y, 1.5D, VANILLA_LAUNCH);

    assertThat(close.damageTaken()).isEqualTo(5D);
  }

  @Test
  void yourOwnTamedCreatureIsNotHurtByTheBurst() {
    k.learn(AbilitySlot.THIRD, 1, OverbuiltCharges.class);
    FakeLiving wolf = k.zombie(0.5D, 2.5D);
    wolf.setTameOwner(k.bench.player.uuid());

    burst(ownCharge(1), 0.5D, SignatureBench.Y, 1.5D, VANILLA_LAUNCH);

    assertThat(wolf.damageTaken()).isZero();
  }

  @Test
  void aRegionThatForbidsHurtingProtectsTheCreatures() {
    k.learn(AbilitySlot.THIRD, 1, OverbuiltCharges.class);
    FakeLiving close = k.zombie(0.5D, 2.5D);
    Protector claim = new Claim(ProtectionCheck.PVE);
    AdaptApi.protection().register(claim);
    try {
      burst(ownCharge(1), 0.5D, SignatureBench.Y, 1.5D, VANILLA_LAUNCH);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(close.damageTaken()).isZero();
  }

  @Test
  void throwingTheLastChargeCraftsFourFromOneRodInTheSameSlot() {
    k.learn(AbilitySlot.THIRD, 1, OverbuiltCharges.class);
    k.bench.player.inventory().setItem(0, ownCharge(1));
    k.bench.player.inventory().setItem(5, rods(2));

    throwLast();

    ItemRef refill = k.bench.player.inventory().item(0);
    assertThat(refill.type()).isEqualTo(WIND_CHARGE);
    assertThat(refill.amount()).isEqualTo(4);
    assertThat(refill.data().get(OverbuiltCharges.OVERBUILT_BY)).isEqualTo(k.bench.player.uuid());
    assertThat(k.bench.player.inventory().item(5).amount()).isEqualTo(1);
  }

  @Test
  void withoutRodsThereIsNoRestock() {
    k.learn(AbilitySlot.THIRD, 1, OverbuiltCharges.class);
    k.bench.player.inventory().setItem(0, ownCharge(1));

    throwLast();

    ItemRef slot = k.bench.player.inventory().item(0);
    assertThat(slot == null || slot.isEmpty()).isTrue();
  }

  @Test
  void aStackThatIsNotEmptyAfterTheThrowIsNotRestocked() {
    k.learn(AbilitySlot.THIRD, 1, OverbuiltCharges.class);
    k.bench.player.inventory().setItem(0, ownCharge(3));
    k.bench.player.inventory().setItem(5, rods(2));

    launch(ownCharge(3));
    k.bench.player.inventory().setItem(0, ownCharge(2));
    k.bench.advance(2);

    assertThat(k.bench.player.inventory().item(0).amount()).isEqualTo(2);
    assertThat(k.bench.player.inventory().item(5).amount()).isEqualTo(2);
  }

  @Test
  void aChargeSomeoneElseCraftedDoesNotRestock() {
    k.learn(AbilitySlot.THIRD, 1, OverbuiltCharges.class);
    ItemRef theirs = charges(1);
    theirs.data().set(OverbuiltCharges.OVERBUILT_BY, UUID.randomUUID());
    k.bench.player.inventory().setItem(0, theirs);
    k.bench.player.inventory().setItem(5, rods(2));

    launch(theirs);
    k.bench.player.inventory().clear(0);
    k.bench.advance(2);

    assertThat(k.bench.count(BREEZE_ROD)).isEqualTo(2);
  }

  private ItemRef craft() {
    CraftItemEvent event = k.bench.adapt.post(new CraftItemEvent(k.bench.player, InventoryKind.WORKBENCH, 0, 0,
        ClickKind.LEFT, InventoryAction.PICKUP_ALL, -1, charges(4), FakeItem.empty(), WIND_CHARGE,
        CraftItemEvent.RecipeKind.SHAPELESS, List.of(FakeItem.of("breeze_rod"))));
    return event.currentItem();
  }

  private static ItemRef charges(int amount) {
    ItemRef item = FakeItem.of("wind_charge");
    item.setAmount(amount);
    return item;
  }

  private static ItemRef rods(int amount) {
    ItemRef item = FakeItem.of("breeze_rod");
    item.setAmount(amount);
    return item;
  }

  private ItemRef ownCharge(int amount) {
    ItemRef item = charges(amount);
    item.data().set(OverbuiltCharges.OVERBUILT_BY, k.bench.player.uuid());
    return item;
  }

  /** Holds {@code held}, throws one and has the charge burst at the given spot after the vanilla knockback. */
  private void burst(ItemRef held, double x, double y, double z, double knockUp) {
    k.bench.player.setVelocity(new Vec3(0D, 0D, 0D));
    FakeProjectile charge = launch(held);
    k.bench.player.setVelocity(new Vec3(0D, knockUp, 0D));
    charge.moveTo(new Loc(k.bench.world, x, y, z));
    k.bench.adapt.post(new ProjectileHitEvent(charge, null, null, null));
    k.bench.advance(2);
  }

  private FakeProjectile launch(ItemRef held) {
    k.bench.player.holding(held);
    k.bench.adapt.post(new PlayerInteractEvent(k.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, held, null,
        null, null, UseResult.DENY, UseResult.DEFAULT));
    FakeProjectile charge = new FakeProjectile(WIND_CHARGE, new Loc(k.bench.world, 0.5D, SignatureBench.Y + 1D, 0.5D));
    charge.setShooter(k.bench.player);
    k.bench.adapt.post(new ProjectileLaunchEvent(charge));
    return charge;
  }

  private void throwLast() {
    launch(k.bench.player.inventory().item(0));
    k.bench.player.inventory().clear(0);
    k.bench.advance(2);
  }

  /** A claim that refuses one kind of action. */
  private record Claim(ProtectionCheck refused) implements Protector {
    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return check != refused;
    }
  }
}
