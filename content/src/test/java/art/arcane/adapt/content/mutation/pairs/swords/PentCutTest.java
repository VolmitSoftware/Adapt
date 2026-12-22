package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.CritMarks;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.BlockedDamage;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Swords leading Blocking, third ability: Pent Cut stores the blows the shield blocks and unloads them in one sword hit. */
class PentCutTest {
  @TempDir
  Path data;

  private RiposteBench swords;
  private PentCut cut;
  private Clock clock;
  private EntityDamageByEntityEvent lastHit;

  @BeforeEach
  void start() {
    swords = new RiposteBench(data, SkillBlocking.class, "blocking", AbilitySlot.THIRD);
    swords.bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(swords.bench.adapt.core(), "systemClock", clock);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void eachBlockedHitStoresOneBlow() {
    ability(1);

    blocked(2D);
    blocked(2D);

    assertThat(cut.stored(swords.bench.player)).isEqualTo(2);
  }

  @Test
  void theBankStopsAtTheLevelCap() {
    ability(1);
    for (int i = 0; i < 6; i++) {
      blocked(2D);
    }
    assertThat(cut.stored(swords.bench.player)).isEqualTo(3);

    ability(3);
    for (int i = 0; i < 6; i++) {
      blocked(2D);
    }
    assertThat(cut.stored(swords.bench.player)).isEqualTo(5);
  }

  @Test
  void theNextSwordHitAddsDamagePerBlowAndEmptiesTheBank() {
    ability(1);
    double oneBlow = unload(1);
    double twoBlows = unload(2);

    assertThat(twoBlows / oneBlow).isCloseTo((4D + 2D * 2.5D) / (4D + 2.5D), within(1.0E-6D));
    assertThat(cut.stored(swords.bench.player)).isZero();
  }

  @Test
  void theTopLevelAddsMorePerBlow() {
    ability(1);
    double first = unload(2) / unload(1);
    ability(3);
    double top = unload(2) / unload(1);

    assertThat(first).isCloseTo((4D + 2D * 2.5D) / (4D + 2.5D), within(1.0E-6D));
    assertThat(top).isCloseTo((4D + 2D * 3.5D) / (4D + 3.5D), within(1.0E-6D));
  }

  @Test
  void threeBlowsMakeTheHitACritical() {
    ability(1);
    double two = unload(2);
    assertThat(lastHit.entity()).isNotNull();
    assertThat(CritMarks.isCritical(lastHit)).isFalse();

    double three = unload(3);

    assertThat(CritMarks.isCritical(lastHit)).isTrue();
    assertThat(three / two).isCloseTo((4D + 3D * 2.5D) * 1.5D / (4D + 2D * 2.5D), within(1.0E-6D));
  }

  @Test
  void theBankExpiresSixSecondsAfterTheLastBlock() {
    ability(1);
    blocked(2D);
    swords.bench.player.setBlocking(false);
    clock.advance(6_001L);

    double expired = swords.hit(swords.zombie, 4D).damage();
    double fresh = unload(1);

    assertThat(fresh / expired).isCloseTo((4D + 2.5D) / 4D, within(1.0E-6D));
    assertThat(cut.stored(swords.bench.player)).isZero();
  }

  @Test
  void aBlockInsideTheWindowRenewsTheBank() {
    ability(1);
    blocked(2D);
    clock.advance(4_000L);
    blocked(2D);
    clock.advance(4_000L);

    assertThat(cut.stored(swords.bench.player)).isEqualTo(2);
  }

  @Test
  void aHitThatIsNotBlockedStoresNothing() {
    ability(1);

    swords.struckBy(swords.zombie, 2D);

    assertThat(cut.stored(swords.bench.player)).isZero();
  }

  @Test
  void aFarmedAttackerStoresNothing() {
    ability(1);
    MobOrigin.record(swords.zombie, CreatureSpawnEvent.Reason.SPAWNER);

    blocked(2D);

    assertThat(cut.stored(swords.bench.player)).isZero();
  }

  @Test
  void aBankIsNotSpentByAnythingButASwordHit() {
    ability(1);
    blocked(2D);
    swords.bench.player.setBlocking(false);
    swords.bench.player.holding(FakeItem.empty());

    EntityDamageByEntityEvent hit = swords.hit(swords.zombie, 1D);

    assertThat(hit.damage()).isLessThan(1D + 2.5D);
    assertThat(cut.stored(swords.bench.player)).isEqualTo(1);
  }

  /** Blocks {@code blows} hits, lowers the shield and swings once; the damage the swing ends with. */
  private double unload(int blows) {
    for (int i = 0; i < blows; i++) {
      blocked(2D);
    }
    swords.bench.player.setBlocking(false);
    lastHit = swords.hit(swords.zombie, 4D);
    return lastHit.damage();
  }

  private void ability(int level) {
    swords.ability(level);
    cut = swords.handler(PentCut.class);
    assertThat(cut).isNotNull();
  }

  /** The zombie's melee hit lands on the raised shield, which takes all of it. */
  private EntityDamageByEntityEvent blocked(double damage) {
    LivingRef from = swords.zombie;
    swords.bench.player.setBlocking(true);
    BlockedDamage all = (double base) -> base;
    return BridgedPost.post(swords.bench.adapt.bus(), () -> new EntityDamageByEntityEvent(swords.bench.player, from, from,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY, all));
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
