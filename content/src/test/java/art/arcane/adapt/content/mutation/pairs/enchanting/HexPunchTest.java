package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareResultEvent;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeInventory;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Unarmed, third ability: Hex Punch turns magic ground off at a grindstone on punched targets. */
class HexPunchTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillUnarmed.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id INVISIBILITY = Id.minecraft("invisibility");

  @Test
  void anUncursedEnchantedSwordArmsABindingHex() {
    bench.ability("enchanting", "unarmed", AbilitySlot.THIRD, 1);

    cleanse(FakeItem.tool("iron_sword", 250).enchant("sharpness", 2));

    for (int i = 0; i < 5; i++) {
      assertThat(punch().hasEffect(SLOWNESS)).isTrue();
    }
    assertThat(punch().hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void anEnchantedBookArmsABindingHex() {
    bench.ability("enchanting", "unarmed", AbilitySlot.THIRD, 1);

    cleanse(Moves.book("sharpness", 2));

    assertThat(punch().hasEffect(SLOWNESS)).isTrue();
  }

  @Test
  void aVanishingCurseArmsTheVanishingHex() {
    bench.ability("enchanting", "unarmed", AbilitySlot.THIRD, 1);

    cleanse(FakeItem.tool("iron_sword", 250).enchant("vanishing_curse", 1));
    TestMob zombie = punch();

    assertThat(zombie.hasEffect(INVISIBILITY)).isTrue();
    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void aNewLiftReplacesTheArmedHex() {
    bench.ability("enchanting", "unarmed", AbilitySlot.THIRD, 1);
    cleanse(FakeItem.tool("iron_sword", 250).enchant("vanishing_curse", 1));
    punch();

    cleanse(FakeItem.tool("iron_sword", 250).enchant("sharpness", 1));

    for (int i = 0; i < 5; i++) {
      TestMob zombie = punch();
      assertThat(zombie.hasEffect(SLOWNESS)).isTrue();
      assertThat(zombie.hasEffect(INVISIBILITY)).isFalse();
    }
    assertThat(punch().hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void aCleansedBindingRootsTheNextFivePunchedTargets() {
    bench.ability("enchanting", "unarmed", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("enchanting", "unarmed", AbilitySlot.THIRD, HexPunch.class)).isNotNull();

    cleanse(FakeItem.tool("iron_sword", 250).enchant("binding_curse", 1));

    for (int i = 0; i < 5; i++) {
      assertThat(punch().hasEffect(SLOWNESS)).isTrue();
    }
    assertThat(punch().hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void theTopLevelHexesFivePunches() {
    bench.ability("enchanting", "unarmed", AbilitySlot.THIRD, 3);

    cleanse(FakeItem.tool("iron_sword", 250).enchant("binding_curse", 1));

    for (int i = 0; i < 5; i++) {
      assertThat(punch().hasEffect(SLOWNESS)).isTrue();
    }
  }

  @Test
  void yourOwnPetIsNotHexedAndKeepsThePunch() {
    bench.ability("enchanting", "unarmed", AbilitySlot.THIRD, 1);
    cleanse(FakeItem.tool("iron_sword", 250).enchant("binding_curse", 1));
    TestMob wolf = TestMob.spawn(bench.platform, "wolf", 1.5D, 0D);
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(bench.player.uuid());

    Moves.hit(bench, bench.player, wolf, 1D);

    assertThat(wolf.hasEffect(SLOWNESS)).isFalse();
    for (int i = 0; i < 5; i++) {
      assertThat(punch().hasEffect(SLOWNESS)).isTrue();
    }
    assertThat(punch().hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void aPunchALaterListenerCancelsHexesNothingAndKeepsThePunch() {
    bench.ability("enchanting", "unarmed", AbilitySlot.THIRD, 1);
    cleanse(FakeItem.tool("iron_sword", 250).enchant("binding_curse", 1));
    LateCanceller canceller = new LateCanceller();
    bench.adapt.core().getRegistrar().register(canceller);

    TestMob zombie = punch();
    bench.adapt.core().getRegistrar().unregister(canceller);

    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
    for (int i = 0; i < 5; i++) {
      assertThat(punch().hasEffect(SLOWNESS)).isTrue();
    }
  }

  @Test
  void aPlainItemLeavesNoHex() {
    bench.ability("enchanting", "unarmed", AbilitySlot.THIRD, 3);

    cleanse(FakeItem.tool("iron_sword", 250));

    assertThat(punch().hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void theLiftedCurseLeavesTheItemSoItCannotBeLiftedAgain() {
    bench.ability("enchanting", "unarmed", AbilitySlot.THIRD, 1);

    ItemRef taken = cleanse(FakeItem.tool("iron_sword", 250).enchant("binding_curse", 1));
    for (int i = 0; i < 5; i++) {
      punch();
    }
    cleanse(taken);

    assertThat(taken.enchantments()).doesNotContainKey(Id.minecraft("binding_curse"));
    assertThat(punch().hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void aCancelledTakeLeavesNoHex() {
    bench.ability("enchanting", "unarmed", AbilitySlot.THIRD, 3);
    ItemRef cursed = FakeItem.tool("iron_sword", 250).enchant("binding_curse", 1);
    open(cursed);

    take(cursed.copy(), InventoryAction.PICKUP_ALL, true);
    bench.advance(2);

    assertThat(punch().hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void aClickThatTakesNothingLeavesNoHex() {
    bench.ability("enchanting", "unarmed", AbilitySlot.THIRD, 3);
    ItemRef cursed = FakeItem.tool("iron_sword", 250).enchant("binding_curse", 1);
    open(cursed);

    take(cursed.copy(), InventoryAction.NOTHING, false);
    bench.advance(2);

    assertThat(punch().hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void aCurseCleansedAwayAtTheGrindstoneStillHexesTheFist() {
    bench.ability("enchanting", "unarmed", AbilitySlot.THIRD, 3);
    ItemRef cursed = FakeItem.tool("iron_sword", 250).enchant("binding_curse", 1);
    FakeInventory grindstone = open(cursed);

    take(cursed.copy(), InventoryAction.PICKUP_ALL, true);
    grindstone.setItem(0, null);
    bench.player.inventory().setItem(20, FakeItem.tool("iron_sword", 250));
    bench.advance(2);

    assertThat(punch().hasEffect(SLOWNESS)).isTrue();
  }

  /** Takes the grindstone result standing, as a vanilla grindstone does: inputs used up, the result on the cursor. */
  private ItemRef cleanse(ItemRef cursed) {
    FakeInventory grindstone = open(cursed);
    InventoryClickEvent click = take(cursed.copy(), InventoryAction.PICKUP_ALL, false);
    if (!click.isCancelled()) {
      grindstone.setItem(0, null);
      grindstone.setItem(2, null);
      bench.player.inventory().setCursor(click.currentItem());
    }
    bench.advance(2);
    ItemRef held = bench.player.inventory().cursor();
    bench.player.inventory().setCursor(FakeItem.empty());
    return held;
  }

  private FakeInventory open(ItemRef cursed) {
    FakeInventory grindstone = new FakeInventory();
    grindstone.setItem(0, cursed);
    grindstone.setItem(2, cursed.copy());
    bench.player.openMenu(grindstone, bench.player.location());
    bench.adapt.post(new PrepareResultEvent(bench.player, InventoryKind.GRINDSTONE, List.of(cursed, FakeItem.empty()),
        cursed.copy()));
    return grindstone;
  }

  private InventoryClickEvent take(ItemRef result, InventoryAction action, boolean cancelled) {
    InventoryClickEvent click = new InventoryClickEvent(bench.player, InventoryKind.GRINDSTONE, InventoryKind.GRINDSTONE, 2, 2,
        SlotKind.RESULT, ClickKind.LEFT, action, -1, result, FakeItem.empty());
    click.setCancelled(cancelled);
    return bench.adapt.post(click);
  }

  private TestMob punch() {
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 1.5D, 0D);
    Moves.hit(bench, bench.player, zombie, 1D);
    return zombie;
  }

  /** A protection or PvP plugin that refuses the hit after Adapt's own listeners have seen it. */
  static final class LateCanceller {
    @Handle(priority = EventPriority.HIGHEST)
    public void on(EntityDamageByEntityEvent e) {
      e.setCancelled(true);
    }
  }
}
