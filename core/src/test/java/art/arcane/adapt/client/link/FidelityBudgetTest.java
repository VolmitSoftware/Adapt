package art.arcane.adapt.client.link;

import art.arcane.adapt.api.fx.FxPriority;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

class FidelityBudgetTest {
  private static final UUID PLAYER = new UUID(0L, 1L);

  @Test
  void ambientStopsBeforeGameplay() {
    AtomicLong now = new AtomicLong();
    FidelityBudget budget = new FidelityBudget(1000, now::get);

    assertThat(budget.admit(PLAYER, 400, FxPriority.AMBIENT)).isTrue();
    assertThat(budget.admit(PLAYER, 1, FxPriority.AMBIENT)).isFalse();
    assertThat(budget.admit(PLAYER, 300, FxPriority.COMBAT)).isTrue();
    assertThat(budget.admit(PLAYER, 300, FxPriority.COMBAT)).isFalse();
    assertThat(budget.admit(PLAYER, 300, FxPriority.GAMEPLAY)).isTrue();
    assertThat(budget.admit(PLAYER, 300, FxPriority.GAMEPLAY)).isFalse();
  }

  @Test
  void gameplayOverrunsAFullTickOnce() {
    AtomicLong now = new AtomicLong();
    FidelityBudget budget = new FidelityBudget(1000, now::get);

    assertThat(budget.admit(PLAYER, 900, FxPriority.GAMEPLAY)).isTrue();
    assertThat(budget.admit(PLAYER, 500, FxPriority.GAMEPLAY)).isTrue();
    assertThat(budget.admit(PLAYER, 1, FxPriority.GAMEPLAY)).isFalse();
  }

  @Test
  void theBudgetRefillsEachTick() {
    AtomicLong now = new AtomicLong();
    FidelityBudget budget = new FidelityBudget(1000, now::get);

    assertThat(budget.admit(PLAYER, 400, FxPriority.AMBIENT)).isTrue();
    assertThat(budget.admit(PLAYER, 400, FxPriority.AMBIENT)).isFalse();
    now.addAndGet(50L);
    assertThat(budget.admit(PLAYER, 400, FxPriority.AMBIENT)).isTrue();
  }

  @Test
  void playersHaveTheirOwnBudget() {
    AtomicLong now = new AtomicLong();
    FidelityBudget budget = new FidelityBudget(1000, now::get);

    assertThat(budget.admit(PLAYER, 400, FxPriority.AMBIENT)).isTrue();
    assertThat(budget.admit(new UUID(0L, 2L), 400, FxPriority.AMBIENT)).isTrue();
  }
}
