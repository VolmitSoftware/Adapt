package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PrePlayerAttackEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Axes, second ability: Next in Line blinks a full-charge axe killer on to the next enemy. */
class NextInLineTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Clock clock;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillAxes.class));
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
    bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aChargedAxeKillBlinksBesideTheNextEnemyFacingItWithTheSwingRefilled() {
    learn(1);
    FakeLiving first = zombie(1.5D);
    FakeLiving next = zombie(5.5D);

    kill(first);

    assertThat(bench.player.location().distance(next.location())).isLessThan(1.5D);
    assertThat(bench.player.location().x()).isLessThan(next.location().x());
    assertThat(bench.player.attackStrength()).isEqualTo(1F);
  }

  @Test
  void whereTheServerCannotSetTheChargeAnAttackSpeedSurgeRefillsTheSwingUntilTheNextHit() {
    learn(1);
    FakeLiving first = zombie(1.5D);
    FakeLiving next = zombie(5.5D);
    double base = bench.player.attributeValue(Attributes.ATTACK_SPEED);

    kill(first, 1F, false);

    assertThat(bench.player.attributeValue(Attributes.ATTACK_SPEED)).isGreaterThan(base * 5D);
    bench.adapt.post(new EntityDamageByEntityEvent(next, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 9D, false, FinalDamage.IDENTITY));
    assertThat(bench.player.attributeValue(Attributes.ATTACK_SPEED)).isEqualTo(base);
  }

  @Test
  void theReachGrowsWithTheLevel() {
    learn(1);
    FakeLiving first = zombie(1.5D);
    FakeLiving far = zombie(7.5D);
    kill(first);
    assertThat(bench.player.location().x()).as("7 blocks is past the first level's reach").isEqualTo(0.5D);

    bench.kit.learn("rift", "axes", AbilitySlot.SECOND, 2);
    clock.advance(2_100L);
    kill(zombie(1.5D));

    assertThat(bench.player.location().distance(far.location())).isLessThan(1.5D);
  }

  @Test
  void aWeakSwingKillDoesNotChain() {
    learn(3);
    FakeLiving first = zombie(1.5D);
    zombie(5.5D);

    kill(first, 0.5F);

    assertThat(bench.player.location().x()).isEqualTo(0.5D);
  }

  @Test
  void anEnemyBehindAWallIsNoDestination() {
    learn(3);
    FakeLiving first = zombie(1.5D);
    zombie(5.5D);
    for (int y = SignatureBench.Y; y <= SignatureBench.Y + 2; y++) {
      for (int z = -2; z <= 2; z++) {
        bench.world.set(3, y, z, "stone");
      }
    }

    kill(first);

    assertThat(bench.player.location().x()).isEqualTo(0.5D);
  }

  @Test
  void playersAreNeverDestinations() {
    learn(3);
    FakeLiving first = zombie(1.5D);
    FakePlayer other = bench.platform.player("Other", 5.5D, SignatureBench.Y, 0.5D);

    kill(first);

    assertThat(bench.player.location().x()).isEqualTo(0.5D);
    assertThat(other.location().x()).isEqualTo(5.5D);
  }

  @Test
  void theDeadCreaturesShredMovesToTheNextTarget() {
    learn(1);
    SunderingCleave cleave = bench.upgrade("axes", SunderingCleave.class, 3);
    FakeLiving first = zombie(1.5D);
    FakeLiving next = zombie(5.5D);
    cleave.shred(bench.player, first, 2);
    assertThat(cleave.stacks(bench.player, first)).isEqualTo(2);

    kill(first);

    assertThat(cleave.stacks(bench.player, next)).as("two plus the killing swing's own").isEqualTo(3);
  }

  @Test
  void theChainStopsAtItsCapAndANewOneStartsAfterTheWindow() {
    learn(1);
    FakeLiving[] line = new FakeLiving[6];
    for (int index = 0; index < line.length; index++) {
      line[index] = zombie(1.5D + (index * 4D));
    }
    for (int link = 0; link < 3; link++) {
      kill(line[link]);
      assertThat(bench.player.location().distance(line[link + 1].location())).as("link " + (link + 1)).isLessThan(1.5D);
      clock.advance(1_100L);
    }

    Loc capped = bench.player.location();
    kill(line[3]);
    assertThat(bench.player.location()).as("a fourth link at the first level").isEqualTo(capped);

    clock.advance(2_100L);
    bench.player.moveTo(line[4].location().add(-1D, 0D, 0D));
    kill(line[4]);
    assertThat(bench.player.location().distance(line[5].location())).as("a new chain").isLessThan(1.5D);
  }

  @Test
  void aSecondKillWithinASecondDoesNotLink() {
    learn(3);
    FakeLiving first = zombie(1.5D);
    FakeLiving second = zombie(5.5D);
    zombie(9.5D);
    kill(first);
    Loc linked = bench.player.location();
    assertThat(linked.distance(second.location())).isLessThan(1.5D);
    clock.advance(500L);

    kill(second);

    assertThat(bench.player.location()).isEqualTo(linked);
  }

  @Test
  void aRefusedArrivalEndsTheChain() {
    learn(3);
    FakeLiving first = zombie(1.5D);
    zombie(5.5D);

    NoEntry.past(3D, () -> {
      kill(first);
      return null;
    });
    assertThat(bench.player.location().x()).isEqualTo(0.5D);

    clock.advance(1_100L);
    kill(zombie(1.5D));
    assertThat(bench.player.location().x()).as("the chain ended at the refusal").isEqualTo(0.5D);
  }

  @Test
  void aPlayerWithoutTheAbilityDoesNotBlink() {
    bench.kit.mutate("rift", "axes");
    FakeLiving first = zombie(1.5D);
    zombie(5.5D);

    kill(first);

    assertThat(bench.player.location().x()).isEqualTo(0.5D);
  }

  private void learn(int level) {
    bench.ability("rift", "axes", AbilitySlot.SECOND, level);
    assertThat(bench.handler("rift", "axes", AbilitySlot.SECOND, NextInLine.class)).isNotNull();
  }

  private FakeLiving zombie(double x) {
    FakeLiving zombie = MutationKit.zombie(bench.world, x, SignatureBench.Y, 0.5D);
    zombie.setAttributeBase(Attributes.ARMOR, 6D);
    return zombie;
  }

  private void kill(FakeLiving target) {
    kill(target, 1F);
  }

  /** A swing at {@code charge} that kills: the pre-attack read, vanilla's charge reset, the hit and the death, then a tick. */
  private void kill(FakeLiving target, float charge) {
    kill(target, charge, true);
  }

  private void kill(FakeLiving target, float charge, boolean settable) {
    bench.player.attackStrength(charge, settable);
    bench.adapt.post(new PrePlayerAttackEntityEvent(bench.player, target, true));
    bench.player.attackStrength(0F, settable);
    bench.adapt.post(new EntityDamageByEntityEvent(target, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 9D * charge, false, FinalDamage.IDENTITY));
    LivingRef dead = target;
    bench.adapt.post(new EntityDeathEvent(dead, bench.player, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        List.of(), 0));
    target.remove();
    bench.advance(2);
  }

  private static final class Clock implements AdaptClock {
    private long millis;

    private Clock(long millis) {
      this.millis = millis;
    }

    void advance(long by) {
      millis += by;
    }

    @Override
    public long millis() {
      return millis;
    }

    @Override
    public long tick() {
      return millis / 50L;
    }
  }
}
