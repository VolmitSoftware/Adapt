package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.UseTimePort;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerStopUsingItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeUseTimes;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Herbalism leading Agility, first ability: Trail Mix bites Hippo meals fast and keeps the run going. */
class TrailMixTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeUseTimes useTimes;
  private TrailMix trail;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillAgility.class));
    useTimes = FakeUseTimes.install();
    bench.player.setFoodLevel(10);
  }

  @AfterEach
  void stop() {
    useTimes.close();
    bench.close();
  }

  @Test
  void aLevelOneBiteTakesTenTicksAndKeepsTheSprintUntilItIsEaten() {
    learn(1);

    ItemRef bread = startEating("bread");

    assertThat(useTimes.useRemaining(bench.player)).isEqualTo(10);
    assertThat(useTimes.stamp(bread)).isEqualTo(new FakeUseTimes.Stamp(1.0D, true));
    finish(bread);
    assertThat(useTimes.stamp(bread)).isNull();
    assertThat(bench.profile.getData().getStat(TrailMix.STAT_BITES)).isEqualTo(1D);
    assertThat(bench.player.heardSounds()).contains(Id.minecraft("entity.generic.eat"));
  }

  @Test
  void theBiteShortensWithLevel() {
    learn(3);

    startEating("cooked_beef");

    assertThat(useTimes.useRemaining(bench.player)).isEqualTo(6);
  }

  @Test
  void biteSpacingIsThreeTwoAndAHalfAndTwoSeconds() {
    learn(1);
    ItemRef first = startEating("bread");
    finish(first);

    ItemRef second = startEating("bread");

    assertThat(useTimes.stamp(second)).isNull();
    assertThat(trail.spacing(bench.player, 1)).isEqualTo(3_000L);
    assertThat(trail.spacing(bench.player, 2)).isEqualTo(2_500L);
    assertThat(trail.spacing(bench.player, 3)).isEqualTo(2_000L);
  }

  @Test
  void aBiteAfterTheSpacingIsFastAgain() throws InterruptedException {
    learn(1);
    trail.getConfig().biteSpacingMillisByLevel = new long[] {40L, 40L, 40L};
    finish(startEating("bread"));
    Thread.sleep(60L);

    ItemRef second = startEating("bread");

    assertThat(useTimes.stamp(second)).isNotNull();
  }

  @Test
  void aPlayerHitPutsBitesBackAtVanillaSpeedWithASixSecondSpacing() {
    learn(3);
    FakePlayer rival = new FakePlayer("Rival", new Loc(bench.world, 3.5D, SignatureBench.Y, 0.5D));
    bench.adapt.post(new EntityDamageByEntityEvent(bench.player, rival, rival, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 2D, false, base -> base));

    ItemRef bread = startEating("bread");

    assertThat(useTimes.stamp(bread)).isNull();
    assertThat(useTimes.useRemaining(bench.player)).isEqualTo(-1);
    assertThat(trail.pvpLocked(bench.player)).isTrue();
    assertThat(trail.spacing(bench.player, 3)).isEqualTo(6_000L);
  }

  @Test
  void excludedFoodsEatAtVanillaSpeed() {
    learn(3);

    ItemRef apple = startEating("golden_apple");
    ItemRef stick = startEating("stick");

    assertThat(useTimes.stamp(apple)).isNull();
    assertThat(useTimes.stamp(stick)).isNull();
    assertThat(useTimes.useRemaining(bench.player)).isEqualTo(-1);
  }

  @Test
  void theStampComesOffOnCancel() {
    stampIsClearedBy((ItemRef item) -> bench.adapt.post(new PlayerStopUsingItemEvent(bench.player, item, 3)));
  }

  @Test
  void theStampComesOffOnSlotChange() {
    stampIsClearedBy((ItemRef item) -> bench.adapt.post(new PlayerItemHeldEvent(bench.player, 0, 1)));
  }

  @Test
  void theStampComesOffOnLogout() {
    stampIsClearedBy((ItemRef item) -> bench.adapt.post(new PlayerQuitEvent(bench.player)));
  }

  @Test
  void theStampComesOffOnDeath() {
    stampIsClearedBy((ItemRef item) -> bench.adapt.post(new PlayerDeathEvent(bench.player, null, null, null,
        DamageCause.FALL, new ArrayList<>(), 0, false, false, 0, 0, 0)));
  }

  @Test
  void aStampNothingEndedComesOffAfterTheBite() {
    learn(1);
    ItemRef bread = startEating("bread");

    bench.advance(30);

    assertThat(useTimes.stamp(bread)).isNull();
  }

  @Test
  void withoutTheUseEffectsComponentTheBiteIsShortAndASpeedModifierStandsInForTheSprint() {
    useTimes.close();
    AdaptPorts.install(UseTimePort.class, new OldServerUseTimes());
    learn(1);

    ItemRef bread = startEating("bread");

    assertThat(bench.player.modifiers(Attributes.MOVEMENT_SPEED)).isNotEmpty();
    finish(bread);
    assertThat(bench.player.modifiers(Attributes.MOVEMENT_SPEED)).isEmpty();
    assertThat(bench.profile.getData().getStat(TrailMix.STAT_BITES)).isEqualTo(1D);
  }

  @Test
  void aMealRaisesTheSlipstreamBonusToTheFloorAndNeverLowersIt() {
    learn(1);
    Slipstream stream = bench.upgrade("agility", Slipstream.class, 3);
    bench.player.setSprinting(true);
    bench.player.setOnGround(true);
    step();

    finish(startEating("bread"));
    step();

    assertThat(stream.bonus(bench.player)).isGreaterThanOrEqualTo(0.2D - 1.0E-6D);
    stream.raiseBonus(bench.player.uuid(), stream.getMaximumSpeedBonus(3));
    step();
    double top = stream.bonus(bench.player);
    trail.getConfig().biteSpacingMillisByLevel = new long[] {0L, 0L, 0L};
    finish(startEating("bread"));
    step();
    assertThat(stream.bonus(bench.player)).isCloseTo(top, within(1.0E-6D));
  }

  private void stampIsClearedBy(Consumer<ItemRef> ending) {
    learn(2);
    ItemRef bread = startEating("bread");
    assertThat(useTimes.stamp(bread)).isNotNull();

    ending.accept(bread);

    assertThat(useTimes.stamp(bread)).isNull();
  }

  private void learn(int level) {
    bench.ability("herbalism", "agility", AbilitySlot.FIRST, level);
    trail = bench.handler("herbalism", "agility", AbilitySlot.FIRST, TrailMix.class);
    bench.upgrade("herbalism", IronStomach.class, 1);
    bench.upgrade("agility", Slipstream.class, 1);
  }

  private ItemRef startEating(String food) {
    ItemRef item = FakeItem.of(food);
    bench.player.setActiveItem(item);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, item, null,
        null, null, null, null));
    return item;
  }

  private void finish(ItemRef item) {
    bench.adapt.post(new PlayerItemConsumeEvent(bench.player, item, Hand.MAIN_HAND, null));
  }

  /** One run step; the run ramp drops a move posted in the same millisecond as the last. */
  private void step() {
    long start = System.currentTimeMillis();
    while (System.currentTimeMillis() <= start + 1L) {
      Thread.onSpinWait();
    }
    Loc from = bench.player.location();
    Loc to = from.add(0D, 0D, 0.2D);
    bench.player.moveTo(to);
    bench.adapt.post(new PlayerMoveEvent(bench.player, from, to));
  }

  /** A 1.21.x server: the bite can be shortened, but no use_effects component exists. */
  private static final class OldServerUseTimes implements UseTimePort {
    @Override
    public boolean setUseRemaining(PlayerRef player, int ticks) {
      return !player.activeItem().isEmpty();
    }
  }
}
