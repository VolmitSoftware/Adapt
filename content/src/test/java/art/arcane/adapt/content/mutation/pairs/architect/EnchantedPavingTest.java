package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.OwnedPlacements;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareAnvilEvent;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static art.arcane.adapt.content.mutation.signature.SignatureBench.Y;
import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Enchanting, second ability: blocks laid from a stack bound to a boots book carry its effect. */
class EnchantedPavingTest {
  private static final Id SOUL_SPEED = Id.minecraft("soul_speed");
  private static final Id FEATHER_FALLING = Id.minecraft("feather_falling");

  @TempDir
  Path data;

  private ArchitectRig rig;
  private OwnedWorld owned;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "enchanting", SkillEnchanting.class);
    owned = new OwnedWorld();
  }

  @AfterEach
  void stop() {
    owned.close();
    rig.close();
  }

  private static FakeItem book(Id enchant, int level) {
    FakeItem book = FakeItem.of("enchanted_book");
    book.setStoredEnchantment(enchant, level);
    return book;
  }

  private PrepareAnvilEvent anvil(ItemRef book) {
    return rig.bench.adapt.post(new PrepareAnvilEvent(rig.bench.player, InventoryKind.ANVIL,
        List.of(new FakeItem(Id.minecraft("stone_bricks"), 64), book), FakeItem.empty(), "", 0));
  }

  private ItemRef bound(int level, Id enchant, int bookLevel) {
    rig.learn(AbilitySlot.SECOND, level, EnchantedPaving.class);
    ItemRef result = anvil(book(enchant, bookLevel)).result();
    rig.bench.adapt.post(new InventoryClickEvent(rig.bench.player, InventoryKind.ANVIL, InventoryKind.ANVIL, 2, 2,
        SlotKind.RESULT, ClickKind.LEFT, InventoryAction.PICKUP_ALL, -1, result, FakeItem.empty()));
    return result;
  }

  /** Places a block from the held stack at x, Y - 1, z as the bench player, then lets the binding land. */
  private BlockRef lay(int x, int z) {
    BlockRef block = rig.block(x, Y - 1, z, "stone_bricks");
    ItemRef held = rig.bench.player.inventory().mainHand();
    rig.bench.adapt.post(new BlockPlaceEvent(rig.bench.player, block, FakeBlockState.of("air"), block.relative(BlockFace.DOWN),
        held.copy(), Hand.MAIN_HAND));
    rig.bench.advance(2);
    return block;
  }

  private void stepTo(int x, int z) {
    Loc from = rig.bench.player.location();
    Loc to = new Loc(rig.bench.world, x + 0.5D, Y, z + 0.5D);
    rig.bench.player.moveTo(to);
    rig.bench.adapt.post(new PlayerMoveEvent(rig.bench.player, from, to));
  }

  @Test
  void anAnvilBindsABootsBookToABlockStack() {
    ItemRef result = bound(1, SOUL_SPEED, 3);

    assertThat(result.type()).isEqualTo(Id.minecraft("stone_bricks"));
    assertThat(result.amount()).isEqualTo(64);
    assertThat(result.data().get(EnchantedPaving.ENCHANT)).isEqualTo(SOUL_SPEED.toString());
    assertThat(result.data().get(EnchantedPaving.LEVEL)).isEqualTo(3);
    assertThat(rig.bench.profile.getData().getStat("architect.enchanted-paving.books-bound")).isEqualTo(1D);
  }

  @Test
  void aBookWithoutABootsEnchantmentBindsNothing() {
    rig.learn(AbilitySlot.SECOND, 1, EnchantedPaving.class);

    assertThat(anvil(book(Id.minecraft("sharpness"), 5)).result().isEmpty()).isTrue();
  }

  @Test
  void oneBookBindsMoreBlocksAtHigherLevels() {
    assertThat(bound(1, SOUL_SPEED, 1).data().get(EnchantedPaving.LEFT)).isEqualTo(64);
    rig.bench.kit.learn("architect", "enchanting", AbilitySlot.SECOND, 2);
    assertThat(anvil(book(SOUL_SPEED, 1)).result().data().get(EnchantedPaving.LEFT)).isEqualTo(128);
    rig.bench.kit.learn("architect", "enchanting", AbilitySlot.SECOND, 3);
    assertThat(anvil(book(SOUL_SPEED, 1)).result().data().get(EnchantedPaving.LEFT)).isEqualTo(256);
  }

  @Test
  void blocksPlacedFromTheStackCarryTheBindingAndSpendTheCount() {
    rig.bench.player.inventory().setMainHand(bound(1, SOUL_SPEED, 3));

    BlockRef block = lay(4, 0);

    OwnedPlacements.Mark mark = OwnedPlacements.at(block);
    assertThat(mark).isNotNull();
    assertThat(EnchantedPaving.Binding.of(mark.tag())).isEqualTo(new EnchantedPaving.Binding(SOUL_SPEED, 3));
    assertThat(rig.bench.player.inventory().mainHand().data().get(EnchantedPaving.LEFT)).isEqualTo(63);
  }

  @Test
  void soulSpeedPavingSpeedsPlayersAndTheirMountsAndStepsOffClean() {
    rig.bench.player.inventory().setMainHand(bound(1, SOUL_SPEED, 3));
    lay(4, 0);
    rig.block(6, Y - 1, 0, "stone");

    stepTo(4, 0);
    assertThat(rig.bench.player.modifier(Attributes.MOVEMENT_SPEED, EnchantedPaving.SPEED).amount()).isEqualTo(0.5D);

    stepTo(6, 0);
    assertThat(rig.bench.player.modifier(Attributes.MOVEMENT_SPEED, EnchantedPaving.SPEED)).isNull();

    FakeLiving horse = rig.bench.world.add(new FakeLiving(Id.minecraft("horse"), new Loc(rig.bench.world, 6.5D, Y, 0.5D)));
    horse.addPassenger(rig.bench.player);
    stepTo(4, 0);
    assertThat(horse.modifier(Attributes.MOVEMENT_SPEED, EnchantedPaving.SPEED)).isNotNull();
    FakeLiving zombie = rig.zombie(4.5D, Y, 0.5D);
    assertThat(zombie.modifier(Attributes.MOVEMENT_SPEED, EnchantedPaving.SPEED)).isNull();
  }

  @Test
  void featherFallingPavingCancelsFallDamageAndPlainGroundDoesNot() {
    rig.bench.player.inventory().setMainHand(bound(1, FEATHER_FALLING, 4));
    lay(4, 0);
    rig.block(6, Y - 1, 0, "stone");

    rig.bench.player.moveTo(new Loc(rig.bench.world, 4.5D, Y, 0.5D));
    EntityDamageEvent onPaving = rig.bench.adapt.post(new EntityDamageEvent(rig.bench.player, DamageCause.FALL,
        Id.minecraft("fall"), 9D, FinalDamage.IDENTITY));
    rig.bench.player.moveTo(new Loc(rig.bench.world, 6.5D, Y, 0.5D));
    EntityDamageEvent offPaving = rig.bench.adapt.post(new EntityDamageEvent(rig.bench.player, DamageCause.FALL,
        Id.minecraft("fall"), 9D, FinalDamage.IDENTITY));

    assertThat(onPaving.isCancelled()).isTrue();
    assertThat(offPaving.isCancelled()).isFalse();
  }

  @Test
  void aBrokenBoundBlockLosesItsBindingAndDropsPlain() {
    rig.bench.player.inventory().setMainHand(bound(1, SOUL_SPEED, 3));
    BlockRef block = lay(4, 0);

    rig.bench.breakBlock(block);
    rig.bench.advance(2);

    assertThat(OwnedPlacements.at(block)).isNull();
    for (ItemRef drop : block.drops(FakeItem.of("diamond_pickaxe"), rig.bench.player)) {
      assertThat(drop.data().has(EnchantedPaving.ENCHANT)).isFalse();
    }
  }
}
