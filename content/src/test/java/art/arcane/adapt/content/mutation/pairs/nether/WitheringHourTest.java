package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.EntityRegainHealthEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class WitheringHourTest {
  private static final Id WITHER = Id.minecraft("wither");
  private static final double IN_X = 6.5D;
  private static final double OUT_X = 60.5D;

  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillChronos.class, "chronos");
    nether.bench.platform.host().effect(WITHER, EffectCategory.HARMFUL, false);
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aMobInTheFieldIsWitheredAtLevelTwoAndSeared() {
    nether.learn(AbilitySlot.FIRST, 1, WitheringHour.class);
    FakeLiving zombie = nether.zombie(IN_X, 0.5D);

    cast();
    nether.bench.advance(10);

    assertThat(zombie.effect(WITHER).amplifier()).isEqualTo(1);
    NetherBurn.Sear sear = NetherBurn.state(zombie);
    assertThat(sear).isNotNull();
    assertThat(sear.dps()).isEqualTo(1D);
  }

  @Test
  void theTopLevelSearsHarder() {
    nether.learn(AbilitySlot.FIRST, 3, WitheringHour.class);
    FakeLiving zombie = nether.zombie(IN_X, 0.5D);

    cast();
    nether.bench.advance(10);

    assertThat(NetherBurn.state(zombie).dps()).isEqualTo(2D);
  }

  @Test
  void witherAndFireTimersStayWhereTheyWereInsideTheField() {
    nether.learn(AbilitySlot.FIRST, 1, WitheringHour.class);
    FakeLiving zombie = nether.zombie(IN_X, 0.5D);
    cast();
    nether.bench.advance(4);
    zombie.setFireTicks(100);
    nether.bench.advance(2);
    zombie.setFireTicks(80);

    nether.bench.advance(40);

    assertThat(zombie.fireTicks()).isEqualTo(100);
    assertThat(zombie.effect(WITHER).durationTicks()).isBetween(36, 40);
    assertThat(NetherBurn.state(zombie).ticksLeft()).isGreaterThanOrEqualTo(20);
  }

  @Test
  void timersRunAgainOnceTheMobLeavesTheField() {
    nether.learn(AbilitySlot.FIRST, 1, WitheringHour.class);
    FakeLiving zombie = nether.zombie(IN_X, 0.5D);
    cast();
    nether.bench.advance(4);
    zombie.setFireTicks(100);
    nether.bench.advance(4);

    zombie.teleport(new Loc(nether.bench.world, OUT_X, SignatureBench.Y, 0.5D), TeleportCause.PLUGIN);
    nether.bench.advance(4);
    zombie.setFireTicks(30);
    nether.bench.advance(10);

    assertThat(zombie.fireTicks()).isEqualTo(30);
  }

  @Test
  void healingIsCancelledInsideTheFieldOnly() {
    nether.learn(AbilitySlot.FIRST, 1, WitheringHour.class);
    FakeLiving inside = nether.zombie(IN_X, 0.5D);
    FakeLiving outside = nether.zombie(OUT_X, 0.5D);
    cast();
    nether.bench.advance(6);

    EntityRegainHealthEvent held = nether.bench.adapt.post(new EntityRegainHealthEvent(inside, 2D,
        EntityRegainHealthEvent.Reason.REGEN));
    EntityRegainHealthEvent free = nether.bench.adapt.post(new EntityRegainHealthEvent(outside, 2D,
        EntityRegainHealthEvent.Reason.REGEN));

    assertThat(held.isCancelled()).isTrue();
    assertThat(free.isCancelled()).isFalse();
  }

  @Test
  void anEnemyPlayerGetsLevelOneAndKeepsHealing() {
    nether.learn(AbilitySlot.FIRST, 3, WitheringHour.class);
    FakePlayer foe = nether.bench.world.add(new FakePlayer("Foe", new Loc(nether.bench.world, IN_X, SignatureBench.Y,
        0.5D)));
    cast();
    nether.bench.advance(10);

    EntityRegainHealthEvent heal = nether.bench.adapt.post(new EntityRegainHealthEvent(foe, 2D,
        EntityRegainHealthEvent.Reason.REGEN));

    assertThat(foe.effect(WITHER).amplifier()).isZero();
    assertThat(heal.isCancelled()).isFalse();
    assertThat(NetherBurn.state(foe)).isNull();
  }

  @Test
  void withoutTheAbilityTheFieldDoesNothingExtra() {
    nether.mutateOnly();
    FakeLiving zombie = nether.zombie(IN_X, 0.5D);

    cast();
    nether.bench.advance(10);

    assertThat(zombie.hasEffect(WITHER)).isFalse();
    assertThat(NetherBurn.state(zombie)).isNull();
  }

  private void cast() {
    ChronosFieldBench.cast(nether.bench, IN_X, SignatureBench.Y, 0.5D);
  }
}
