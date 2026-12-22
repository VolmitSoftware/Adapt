package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemEquipmentSlot;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.mockito.invocation.InvocationOnMock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

class TowerShieldsTest extends GolemAbilityTest {
  private final Map<GolemEquipmentSlot, ItemRef> worn = new EnumMap<>(GolemEquipmentSlot.class);

  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillBlocking.class;
  }

  @Override
  String partner() {
    return "blocking";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.SECOND;
  }

  /** A golem whose handle keeps its equipment in {@link #worn}, standing at (x, 0.5) and facing +z. */
  private GolemRig.Golem golem(GolemBody body, double x, boolean shielded) {
    GolemRig.Golem golem = rig.golem(body, GolemCoreType.GUARDIAN, x, 0.5D);
    when(golem.state().equipment()).thenAnswer((InvocationOnMock call) -> {
      Map<GolemEquipmentSlot, String> stored = new EnumMap<>(GolemEquipmentSlot.class);
      worn.keySet().forEach((GolemEquipmentSlot slot) -> stored.put(slot, "stored"));
      return stored;
    });
    when(golem.handle().equip(any(GolemEquipmentSlot.class), any(ItemRef.class))).thenAnswer((InvocationOnMock call) -> {
      worn.put(call.getArgument(0), call.getArgument(1));
      return true;
    });
    when(golem.handle().unequip(any(GolemEquipmentSlot.class), any(String.class))).thenAnswer((InvocationOnMock call) ->
        Optional.ofNullable(worn.remove((GolemEquipmentSlot) call.getArgument(0))));
    if (shielded) {
      worn.put(GolemEquipmentSlot.OFF_HAND, FakeItem.tool("shield", 336));
    }
    return golem;
  }

  private FakeLiving front(String type) {
    return mob(type, 0.5D, 4.5D);
  }

  private FakeLiving behind(String type) {
    return mob(type, 0.5D, -3.5D);
  }

  /** Never lets a Perfect Guard fire on its own unless the test asks for it, so plain reductions can be read. */
  private TowerShields quiet(int perfectGapMillis) {
    TowerShields shields = handler(TowerShields.class);
    shields.getConfig().perfectEveryMillisByLevel = new long[]{perfectGapMillis, perfectGapMillis, perfectGapMillis};
    return shields;
  }

  @Test
  void aFrontalShotIsCutByHalfAtLevelOne() {
    learn(1);
    quiet(600_000);
    GolemRig.Golem golem = golem(GolemBody.IRON, 0.5D, true);

    assertThat(rig.shot(golem.mob(), front("skeleton"), "arrow", 10D).damage()).isCloseTo(5D, within(1.0E-9D));
  }

  @Test
  void aLevelChangeScalesTheCut() {
    learn(3);
    quiet(600_000);
    GolemRig.Golem golem = golem(GolemBody.IRON, 0.5D, true);

    assertThat(rig.shot(golem.mob(), front("skeleton"), "arrow", 10D).damage()).isCloseTo(1D, within(1.0E-9D));
  }

  @Test
  void aHitFromBehindTakesFullDamage() {
    learn(1);
    quiet(600_000);
    GolemRig.Golem golem = golem(GolemBody.IRON, 0.5D, true);

    EntityDamageByEntityEvent hit = rig.shot(golem.mob(), behind("skeleton"), "arrow", 10D);

    assertThat(hit.damage()).isEqualTo(10D);
    assertThat(hit.isCancelled()).isFalse();
  }

  @Test
  void aGolemWithoutAShieldTakesFullDamage() {
    learn(1);
    quiet(600_000);
    GolemRig.Golem golem = golem(GolemBody.IRON, 0.5D, false);

    assertThat(rig.shot(golem.mob(), front("skeleton"), "arrow", 10D).damage()).isEqualTo(10D);
  }

  @Test
  void aPerfectGuardCancelsTheHitAndThrowsTheAttackerBack() {
    learn(1);
    GolemRig.Golem golem = golem(GolemBody.IRON, 0.5D, true);
    FakeLiving zombie = front("zombie");
    List<AdaptEffectEvent> cues = watchCues();

    EntityDamageByEntityEvent hit = rig.hit(golem.mob(), zombie, 10D);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(zombie.velocity().z()).isPositive();
    assertThat(named(cues, GolemancyDeclarations.CUE_TOWER_SHIELD)).singleElement()
        .satisfies((AdaptEffectEvent cue) -> assertThat(cue.args().flag("perfect")).isTrue());
  }

  @Test
  void aPerfectGuardFiresAtMostOncePerGap() {
    learn(1);
    quiet(600_000);
    GolemRig.Golem golem = golem(GolemBody.IRON, 0.5D, true);
    FakeLiving zombie = front("zombie");

    EntityDamageByEntityEvent first = rig.hit(golem.mob(), zombie, 10D);
    EntityDamageByEntityEvent second = rig.hit(golem.mob(), zombie, 10D);

    assertThat(first.isCancelled()).isTrue();
    assertThat(second.isCancelled()).isFalse();
    assertThat(second.damage()).isCloseTo(5D, within(1.0E-9D));
  }

  @Test
  void eachBlockedHitWearsTheShieldOnePoint() {
    learn(1);
    quiet(600_000);
    GolemRig.Golem golem = golem(GolemBody.IRON, 0.5D, true);

    rig.shot(golem.mob(), front("skeleton"), "arrow", 10D);

    assertThat(worn.get(GolemEquipmentSlot.OFF_HAND).damage()).isEqualTo(1);
  }

  @Test
  void sneakingWithAShieldHandsItToTheGolemAndEmptyHandTakesItBack() {
    learn(1);
    GolemRig.Golem golem = golem(GolemBody.IRON, 0.5D, false);
    bench.player.setSneaking(true);
    bench.player.inventory().setMainHand(FakeItem.tool("shield", 336));

    bench.adapt.post(new PlayerInteractEntityEvent(bench.player, golem.mob(), Hand.MAIN_HAND, new Vec3(0D, 1D, 0D)));

    assertThat(worn).containsKey(GolemEquipmentSlot.OFF_HAND);
    assertThat(bench.player.inventory().mainHand().isEmpty()).isTrue();

    bench.advance(10);
    bench.adapt.post(new PlayerInteractEntityEvent(bench.player, golem.mob(), Hand.MAIN_HAND, new Vec3(0D, 1D, 0D)));

    assertThat(worn).isEmpty();
    assertThat(bench.player.inventory().mainHand().type().path()).isEqualTo("shield");
  }

  @Test
  void aStandingPlayerDoesNotHandOverTheShield() {
    learn(1);
    GolemRig.Golem golem = golem(GolemBody.IRON, 0.5D, false);
    bench.player.inventory().setMainHand(FakeItem.tool("shield", 336));

    bench.adapt.post(new PlayerInteractEntityEvent(bench.player, golem.mob(), Hand.MAIN_HAND, new Vec3(0D, 1D, 0D)));

    assertThat(worn).isEmpty();
  }

  @Test
  void aCopperGolemCannotCarryTheShield() {
    learn(1);
    GolemRig.Golem golem = golem(GolemBody.COPPER, 0.5D, false);
    bench.player.setSneaking(true);
    bench.player.inventory().setMainHand(FakeItem.tool("shield", 336));

    bench.adapt.post(new PlayerInteractEntityEvent(bench.player, golem.mob(), Hand.MAIN_HAND, new Vec3(0D, 1D, 0D)));

    assertThat(worn).isEmpty();
  }
}
