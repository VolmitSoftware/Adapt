package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerStopUsingItemEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.FakeUseTimes;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Agility leading Ranged, second ability: Run and Gun keeps the run going while you draw. */
class RunAndGunTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeUseTimes useTimes;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillRanged.class));
    useTimes = FakeUseTimes.install();
  }

  @AfterEach
  void stop() {
    useTimes.close();
    bench.close();
  }

  @Test
  void aDrawAtASprintKeepsTheSpeedShareThroughUseEffects() {
    learn(1);
    ItemRef bow = bowInHand();

    sprint(true);
    draw(bow);

    assertThat(useTimes.stamp(held())).isEqualTo(new FakeUseTimes.Stamp(0.6D, true));
    assertThat(RunAndGun.marked(held())).isTrue();
    assertThat(gun().drawing(bench.player)).isTrue();
  }

  @Test
  void theTopLevelKeepsTheFullRunSpeed() {
    learn(3);
    bowInHand();

    sprint(true);

    assertThat(useTimes.stamp(held()).speedMultiplier()).isEqualTo(1.0D);
  }

  @Test
  void aDrawFromStandingIsTheVanillaCrawl() {
    learn(3);
    ItemRef bow = bowInHand();

    draw(bow);

    assertThat(useTimes.stamp(held())).isNull();
    assertThat(gun().drawing(bench.player)).isFalse();
  }

  @Test
  void aDrawJustAfterTheSprintStillCounts() {
    learn(2);
    ItemRef bow = bowInHand();
    sprint(true);
    sprint(false);

    draw(bow);
    bench.advance(20);

    assertThat(gun().drawing(bench.player)).isTrue();
    assertThat(useTimes.stamp(held())).isEqualTo(new FakeUseTimes.Stamp(0.8D, true));
  }

  @Test
  void slipstreamsRampHoldsThroughTheDraw() {
    learn(1);
    ItemRef bow = bowInHand();
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
    AgilityParents.topSpeed(bench);
    double top = AgilityMoves.runBonus(bench.player);
    sprint(true);
    draw(bow);

    sprint(false);

    assertThat(top).isPositive();
    assertThat(AgilityMoves.runBonus(bench.player)).isEqualTo(top);
  }

  @Test
  void loosingEndsTheHoldAndAStoppedRunDropsTheStamp() {
    learn(1);
    ItemRef bow = bowInHand();
    sprint(true);
    draw(bow);
    bench.player.setSprinting(false);

    bench.adapt.post(new PlayerStopUsingItemEvent(bench.player, bow, 20));

    assertThat(gun().drawing(bench.player)).isFalse();
    assertUnstamped(held());
  }

  @Test
  void theStampComesOffOnSwapDropAndLogout() {
    learn(2);
    bowInHand();

    sprint(true);
    bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player, FakeItem.empty(), held()));
    assertUnstamped(held());

    sprint(true);
    ItemRef dropped = held();
    bench.adapt.post(new PlayerDropItemEvent(bench.player, new FakeItemEntity(bench.player.location(), dropped)));
    assertUnstamped(dropped);

    sprint(true);
    List<ItemRef> drops = new ArrayList<>(List.of(held()));
    bench.adapt.post(new PlayerDeathEvent(bench.player, null, null, null, DamageCause.ENTITY_ATTACK, drops, 0, false, false,
        0, 0, 0));
    assertUnstamped(drops.get(0));

    sprint(true);
    bench.adapt.post(new PlayerQuitEvent(bench.player));
    assertUnstamped(held());
  }

  @Test
  void aServerWithoutTheComponentHoldsTheRampOnly() {
    useTimes.close();
    learn(1);
    ItemRef bow = bowInHand();
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
    AgilityParents.topSpeed(bench);
    double top = AgilityMoves.runBonus(bench.player);
    sprint(true);
    draw(bow);

    sprint(false);

    assertThat(RunAndGun.marked(held())).isFalse();
    assertThat(gun().drawing(bench.player)).isTrue();
    assertThat(AgilityMoves.runBonus(bench.player)).isEqualTo(top);
    useTimes = FakeUseTimes.install();
  }

  @Test
  void withoutTheMutationABowAtASprintStaysVanilla() {
    bowInHand();

    sprint(true);

    assertThat(useTimes.stamp(held())).isNull();
  }

  private void assertUnstamped(ItemRef item) {
    assertThat(useTimes.stamp(item)).isNull();
    assertThat(RunAndGun.marked(item)).isFalse();
  }

  private ItemRef held() {
    return bench.player.inventory().mainHand();
  }

  private ItemRef bowInHand() {
    ItemRef bow = FakeItem.tool("bow", 384);
    bench.player.inventory().setItem(bench.player.inventory().heldSlot(), bow);
    return bow;
  }

  private void sprint(boolean sprinting) {
    bench.player.setSprinting(sprinting);
    bench.adapt.post(new PlayerToggleSprintEvent(bench.player, sprinting));
  }

  private void draw(ItemRef bow) {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, held(), null,
        null, null, UseResult.DENY, UseResult.DEFAULT));
    bench.player.setActiveItem(held());
    bench.player.setHandRaised(true);
  }

  private RunAndGun gun() {
    return bench.handler("agility", "ranged", AbilitySlot.SECOND, RunAndGun.class);
  }

  private void learn(int level) {
    bench.ability("agility", "ranged", AbilitySlot.SECOND, level);
  }
}
