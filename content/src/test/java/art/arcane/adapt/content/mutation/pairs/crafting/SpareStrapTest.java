package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.item.BackpackItem;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemBreakEvent;
import art.arcane.adapt.platform.event.player.ShieldDisableEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Blocking, first ability: Spare Strap swaps a carried shield onto the arm when the guard is knocked down. */
class SpareStrapTest {
  private static final int KNOCKED = 10;
  private static final int SPARE = 50;
  private static final int DISABLE_TICKS = 100;

  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillBlocking.class, "blocking");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void anAxeDisableStrapsTheSpareOnReadyToRaise() {
    learn(1);
    List<AdaptEffectEvent> cues = craft.cues(CraftingPairCues.SPARE_STRAP);
    guard(KNOCKED);
    craft.bench.player.inventory().setItem(5, shield(SPARE));

    ShieldDisableEvent e = disable(DISABLE_TICKS);

    assertThat(craft.bench.player.inventory().offHand().damage()).isEqualTo(SPARE);
    assertThat(e.ticks()).isZero();
    assertThat(e.isCancelled()).isFalse();
    assertThat(craft.bench.player.isBlocking()).isFalse();
    ItemRef knocked = knocked();
    assertThat(knocked).isNotNull();
    assertThat(SpareStrap.lockedFor(knocked)).isPositive();
    assertThat(cues).hasSize(1);
  }

  @Test
  void atTheTopLevelTheSpareComesUpAlreadyRaised() {
    learn(3);
    guard(KNOCKED);
    craft.bench.player.inventory().setItem(5, shield(SPARE));

    ShieldDisableEvent e = disable(DISABLE_TICKS);

    assertThat(e.isCancelled()).isTrue();
    assertThat(craft.bench.player.isBlocking()).isTrue();
    assertThat(craft.bench.player.inventory().offHand().damage()).isEqualTo(SPARE);
  }

  @Test
  void withNoSpareTheDisableStands() {
    learn(3);
    guard(KNOCKED);

    ShieldDisableEvent e = disable(DISABLE_TICKS);

    assertThat(e.ticks()).isEqualTo(DISABLE_TICKS);
    assertThat(e.isCancelled()).isFalse();
    assertThat(craft.bench.player.inventory().offHand().damage()).isEqualTo(KNOCKED);
  }

  @Test
  void theKnockedShieldRefusesToBlockUntilItsTimeIsUp() throws InterruptedException {
    learn(1);
    guard(KNOCKED);
    craft.bench.player.inventory().setItem(5, shield(SPARE));
    disable(2);
    ItemRef knocked = knocked();
    craft.bench.player.inventory().setOffHand(knocked);

    assertThat(raise(knocked).useItem()).isEqualTo(UseResult.DENY);
    Thread.sleep(150L);
    assertThat(raise(craft.bench.player.inventory().offHand()).useItem()).isNotEqualTo(UseResult.DENY);
    assertThat(SpareStrap.lockedFor(craft.bench.player.inventory().offHand())).isZero();
  }

  @Test
  void theCooldownLetsTheNextDisableThrough() {
    learn(3);
    guard(KNOCKED);
    craft.bench.player.inventory().setItem(5, shield(SPARE));
    craft.bench.player.inventory().setItem(6, shield(SPARE + 1));
    craft.bench.player.setBlocking(false);
    disable(DISABLE_TICKS);

    ShieldDisableEvent second = disable(DISABLE_TICKS);

    assertThat(second.ticks()).isEqualTo(DISABLE_TICKS);
    assertThat(craft.bench.player.inventory().offHand().damage()).isEqualTo(SPARE);
  }

  @Test
  void aBrokenShieldIsReplacedFromTheInventory() {
    learn(1);
    craft.bench.player.inventory().setItem(5, shield(SPARE));
    ItemRef broken = shield(335);
    craft.bench.player.inventory().setOffHand(FakeItem.empty());

    craft.bench.adapt.post(new PlayerItemBreakEvent(craft.bench.player, broken));
    craft.bench.advance(2);

    assertThat(craft.bench.player.inventory().offHand().damage()).isEqualTo(SPARE);
    assertThat(craft.bench.player.inventory().item(5).isEmpty()).isTrue();
  }

  @Test
  void aSpareInACarriedBackpackStrapsOn() {
    learn(1);
    guard(KNOCKED);
    ItemRef pack = BackpackItem.create(BackpackItem.Data.of("pack", BackpackItem.Mode.SLOTS, 9, 1));
    ItemRef[] contents = new ItemRef[9];
    contents[0] = shield(SPARE);
    BackpackItem.writeContents(pack, contents);
    craft.bench.player.inventory().setItem(9, pack);

    disable(DISABLE_TICKS);

    assertThat(craft.bench.player.inventory().offHand().damage()).isEqualTo(SPARE);
    assertThat(BackpackItem.readContents(craft.bench.player.inventory().item(9))).allMatch(
        (ItemRef stored) -> stored == null || stored.isEmpty());
  }

  @Test
  void withoutTheAbilityNothingIsSwapped() {
    craft.mutateOnly();
    guard(KNOCKED);
    craft.bench.player.inventory().setItem(5, shield(SPARE));

    ShieldDisableEvent e = disable(DISABLE_TICKS);

    assertThat(e.ticks()).isEqualTo(DISABLE_TICKS);
    assertThat(craft.bench.player.inventory().offHand().damage()).isEqualTo(KNOCKED);
  }

  private void learn(int level) {
    craft.ability(AbilitySlot.FIRST, level, SpareStrap.class);
  }

  private void guard(int damage) {
    craft.bench.player.inventory().setOffHand(shield(damage));
    craft.bench.player.setBlocking(true);
  }

  private static ItemRef shield(int damage) {
    ItemRef shield = FakeItem.tool("shield", 336);
    shield.setDamage(damage);
    return shield;
  }

  private ShieldDisableEvent disable(int ticks) {
    FakeLiving brute = MutationKit.zombie(craft.bench.world, 0.5D, 61D, 2.5D);
    return craft.bench.adapt.post(new ShieldDisableEvent(craft.bench.player, craft.bench.player.inventory().offHand(),
        brute, ticks));
  }

  private PlayerInteractEvent raise(ItemRef shield) {
    return craft.bench.adapt.post(new PlayerInteractEvent(craft.bench.player, InteractAction.RIGHT_CLICK_AIR,
        Hand.OFF_HAND, shield, null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  private ItemRef knocked() {
    for (int slot = 0; slot < 36; slot++) {
      ItemRef item = craft.bench.player.inventory().item(slot);
      if (item != null && item.damage() == KNOCKED && item.type().path().equals("shield")) {
        return item;
      }
    }
    return null;
  }
}
