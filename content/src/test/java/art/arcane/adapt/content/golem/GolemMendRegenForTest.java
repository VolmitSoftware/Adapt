package art.arcane.adapt.content.golem;

import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class GolemMendRegenForTest {
  @Test
  void regenForAsksTheRegisteredMenderAndClampsItsAnswer() {
    LivingRef pet = mock(LivingRef.class);
    PlayerRef owner = mock(PlayerRef.class);
    AtomicReference<Double> answer = new AtomicReference<>(1.5D);
    GolemMend.Mender mender = new GolemMend.Mender() {
      @Override
      public long regenIntervalMillis() {
        return 1_000L;
      }

      @Override
      public double regen(GolemHandle handle, GolemMend.RegenSenses senses) {
        return 0D;
      }

      @Override
      public double regenFor(LivingRef entity, PlayerRef player) {
        return answer.get();
      }

      @Override
      public boolean shatters(GolemHandle handle) {
        return false;
      }

      @Override
      public void shattered(GolemHandle handle, Loc at) {
      }
    };
    assertThat(GolemMend.regenFor(pet, owner)).isZero();
    GolemMend.register(mender);
    try {
      assertThat(GolemMend.regenFor(pet, owner)).isEqualTo(1.5D);
      answer.set(Double.NaN);
      assertThat(GolemMend.regenFor(pet, owner)).isZero();
      answer.set(-2D);
      assertThat(GolemMend.regenFor(pet, owner)).isZero();
      Loc fell = new Loc(mock(WorldRef.class), 0D, 64D, 0D);
      assertThat(GolemMend.coreDrop(mock(GolemHandle.class), fell)).isSameAs(fell);
    } finally {
      GolemMend.unregister(mender);
    }
  }
}
