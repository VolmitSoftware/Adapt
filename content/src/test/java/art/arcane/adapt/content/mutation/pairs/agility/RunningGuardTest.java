package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeUseTimes;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Agility leading Blocking, first ability: Running Guard keeps the run going with the shield raised. */
class RunningGuardTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeUseTimes useTimes;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillBlocking.class));
    useTimes = FakeUseTimes.install();
  }

  @AfterEach
  void stop() {
    useTimes.close();
    bench.close();
  }

  @Test
  void aShieldRaisedAtASprintCarriesUseEffectsAtTheLevelShare() {
    learn(1);
    ItemRef shield = shieldInOffHand();

    sprint(true);
    raise(shield);

    assertThat(useTimes.stamp(bench.player.inventory().offHand())).isEqualTo(new FakeUseTimes.Stamp(0.65D, true));
    assertThat(RunningGuard.marked(bench.player.inventory().offHand())).isTrue();
    assertThat(guard().guarding(bench.player)).isTrue();
  }

  @Test
  void theTopLevelKeepsTheFullRunSpeed() {
    learn(3);
    shieldInOffHand();

    sprint(true);

    assertThat(useTimes.stamp(bench.player.inventory().offHand()).speedMultiplier()).isEqualTo(1.0D);
  }

  @Test
  void aShieldRaisedFromStandingGivesTheVanillaCrawl() {
    learn(3);
    ItemRef shield = shieldInOffHand();

    raise(shield);

    assertThat(useTimes.stamp(bench.player.inventory().offHand())).isNull();
    assertThat(guard().guarding(bench.player)).isFalse();
  }

  @Test
  void aRaiseJustAfterTheSprintStillCounts() {
    learn(1);
    ItemRef shield = shieldInOffHand();
    sprint(true);
    sprint(false);

    raise(shield);
    bench.advance(20);

    assertThat(guard().guarding(bench.player)).isTrue();
    assertThat(useTimes.stamp(bench.player.inventory().offHand())).isNotNull();
  }

  @Test
  void aStoppedRunWithoutAGuardLosesTheStampAfterTheGrace() {
    learn(1);
    shieldInOffHand();
    sprint(true);

    sprint(false);
    bench.advance(20);

    assertThat(useTimes.stamp(bench.player.inventory().offHand())).isNull();
    assertThat(RunningGuard.marked(bench.player.inventory().offHand())).isFalse();
  }

  @Test
  void theStampComesOffOnSwapDropDeathAndLogout() {
    learn(2);
    shieldInOffHand();

    sprint(true);
    bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player, FakeItem.empty(), bench.player.inventory().offHand()));
    assertUnstamped(bench.player.inventory().offHand());

    sprint(true);
    ItemRef dropped = bench.player.inventory().offHand();
    bench.adapt.post(new PlayerDropItemEvent(bench.player, new FakeItemEntity(bench.player.location(), dropped)));
    assertUnstamped(dropped);

    sprint(true);
    List<ItemRef> drops = new ArrayList<>(List.of(bench.player.inventory().offHand()));
    bench.adapt.post(new PlayerDeathEvent(bench.player, null, null, null, DamageCause.ENTITY_ATTACK, drops, 0, false, false,
        0, 0, 0));
    assertUnstamped(drops.get(0));

    sprint(true);
    bench.adapt.post(new PlayerQuitEvent(bench.player));
    assertUnstamped(bench.player.inventory().offHand());
  }

  @Test
  void aStampedShieldInAnotherPlayersInventoryIsCleaned() {
    learn(1);
    FakePlayer rival = bench.world.add(new FakePlayer("Rival", new Loc(bench.world, 4.5D, SignatureBench.Y, 0.5D)));
    ItemRef traded = FakeItem.tool("shield", 336);
    useTimes.stampUseEffects(traded, 0.8D, true);
    traded.data().set(RunningGuard.MARK, bench.player.uuid().toString());
    rival.inventory().setItem(3, traded);

    bench.adapt.post(new PlayerJoinEvent(rival));

    assertUnstamped(rival.inventory().item(3));
  }

  @Test
  void slipstreamsBonusDoesNotResetWhileGuarding() {
    learn(1);
    ItemRef shield = shieldInOffHand();
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
    AgilityParents.topSpeed(bench);
    double top = AgilityMoves.runBonus(bench.player);
    sprint(true);
    raise(shield);

    sprint(false);

    assertThat(top).isPositive();
    assertThat(AgilityMoves.runBonus(bench.player)).isEqualTo(top);
  }

  @Test
  void withoutAGuardTheSprintStopResetsTheRamp() {
    learn(1);
    shieldInOffHand();
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
    AgilityParents.topSpeed(bench);

    sprint(true);
    sprint(false);

    assertThat(AgilityMoves.runBonus(bench.player)).isZero();
  }

  @Test
  void aServerWithoutTheComponentHoldsTheRampOnly() {
    useTimes.close();
    learn(1);
    ItemRef shield = shieldInOffHand();
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
    AgilityParents.topSpeed(bench);
    double top = AgilityMoves.runBonus(bench.player);
    sprint(true);
    raise(shield);

    sprint(false);

    assertThat(RunningGuard.marked(bench.player.inventory().offHand())).isFalse();
    assertThat(guard().guarding(bench.player)).isTrue();
    assertThat(AgilityMoves.runBonus(bench.player)).isEqualTo(top);
    useTimes = FakeUseTimes.install();
  }

  @Test
  void aBlockedHitStillWearsTheShieldAndTheRunGoesOn() {
    learn(1);
    ItemRef shield = shieldInOffHand();
    sprint(true);
    raise(shield);

    EntityDamageByEntityEvent hit = AgilityParents.struck(bench, AgilityMob.at(bench, "zombie", 0.5D, 1.5D));

    assertThat(hit.isCancelled()).isFalse();
    assertThat(hit.damage()).isEqualTo(3D);
    assertThat(bench.player.inventory().offHand().isUnbreakable()).isFalse();
    assertThat(guard().guarding(bench.player)).isTrue();
    assertThat(useTimes.stamp(bench.player.inventory().offHand())).isNotNull();
  }

  @Test
  void withoutTheMutationAShieldAtASprintStaysVanilla() {
    shieldInOffHand();

    sprint(true);

    assertThat(useTimes.stamp(bench.player.inventory().offHand())).isNull();
  }

  private void assertUnstamped(ItemRef item) {
    assertThat(useTimes.stamp(item)).isNull();
    assertThat(RunningGuard.marked(item)).isFalse();
  }

  private ItemRef shieldInOffHand() {
    ItemRef shield = FakeItem.tool("shield", 336);
    bench.player.inventory().setOffHand(shield);
    return shield;
  }

  private void sprint(boolean sprinting) {
    bench.player.setSprinting(sprinting);
    bench.adapt.post(new PlayerToggleSprintEvent(bench.player, sprinting));
  }

  private void raise(ItemRef shield) {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.OFF_HAND, shield, null, null,
        null, UseResult.DENY, UseResult.DEFAULT));
    bench.player.setBlocking(true);
  }

  private RunningGuard guard() {
    return bench.handler("agility", "blocking", AbilitySlot.FIRST, RunningGuard.class);
  }

  private void learn(int level) {
    bench.ability("agility", "blocking", AbilitySlot.FIRST, level);
  }
}
