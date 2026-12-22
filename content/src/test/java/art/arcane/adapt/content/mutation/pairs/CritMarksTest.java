package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CritMarksTest {
  private final FakeWorld world = new FakeWorld("world");
  private final FakePlayer player = new FakePlayer("Striker", new Loc(world, 0D, 64D, 0D));
  private final FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(world, 1D, 64D, 0D));

  @Test
  void aVanillaCritReadsCritical() {
    assertThat(CritMarks.isCritical(hit(true))).isTrue();
    assertThat(CritMarks.isCritical(hit(false))).isFalse();
  }

  @Test
  void aMarkedHitReadsCriticalAtEveryPriorityOfItsDispatch() {
    EntityDamageByEntityEvent low = hit(false);
    CritMarks.mark(low);
    EntityDamageByEntityEvent monitor = hit(false);
    monitor.setDispatchId(low.dispatchId());

    assertThat(CritMarks.isCritical(low)).isTrue();
    assertThat(CritMarks.isCritical(monitor)).isTrue();
  }

  @Test
  void aMarkDoesNotLeakToTheNextHit() {
    CritMarks.mark(hit(false));

    assertThat(CritMarks.isCritical(hit(false))).isFalse();
  }

  @Test
  void aMarkMadeOnAnotherThreadIsNotSeenHere() throws InterruptedException {
    EntityDamageByEntityEvent e = hit(false);
    Thread other = new Thread(() -> CritMarks.mark(e));
    other.start();
    other.join();

    assertThat(CritMarks.isCritical(e)).isFalse();
  }

  private EntityDamageByEntityEvent hit(boolean critical) {
    return new EntityDamageByEntityEvent(zombie, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 4D, critical, FinalDamage.IDENTITY);
  }
}
