package art.arcane.adapt.content.adaptation.herbalism;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GrowthWorkBudgetTest {
  @Test
  void sharesOneTickAcrossFourBusyEnginesAndRecoversAfterIdle() {
    GrowthWorkBudget budget = new GrowthWorkBudget(64);
    assertThat(budget.take(1, 32)).isEqualTo(32);
    assertThat(budget.take(1, 32)).isEqualTo(30);
    assertThat(budget.take(1, 32)).isOne();
    assertThat(budget.take(1, 32)).isOne();
    for (int i = 0; i < 4; i++) {
      assertThat(budget.take(2, 32)).isEqualTo(16);
    }
    for (int tick = 4; tick <= 10; tick += 2) {
      budget.take(tick - 1, 0);
      for (int i = 0; i < 4; i++) {
        assertThat(budget.take(tick, 32)).isEqualTo(16);
      }
    }
    assertThat(budget.take(15, 32)).isEqualTo(16);
    assertThat(budget.take(16, 32)).isEqualTo(32);
  }

  @Test
  void futureMutationsReturnTheirShareOnlyToTheCurrentTick() {
    GrowthWorkBudget budget = new GrowthWorkBudget(32);
    assertThat(budget.take(2, 16)).isEqualTo(16);
    budget.refund(2, 14);
    assertThat(budget.take(2, 16)).isEqualTo(16);
    assertThat(budget.take(2, 16)).isEqualTo(13);
    assertThat(budget.take(3, 16)).isEqualTo(10);
    budget.refund(2, 10);
    assertThat(budget.take(3, 16)).isEqualTo(11);
  }

  @Test
  void laterQueuesUseUnspentShares() {
    GrowthWorkBudget budget = new GrowthWorkBudget(32);
    for (int i = 0; i < 3; i++) {
      budget.take(7, 16);
    }
    assertThat(budget.take(8, 0)).isZero();
    assertThat(budget.take(8, 2)).isEqualTo(2);
    assertThat(budget.take(8, 16)).isEqualTo(15);
    assertThat(budget.take(8, 16)).isEqualTo(14);
    assertThat(budget.take(8, 1)).isOne();
    assertThat(budget.take(8, 1)).isZero();
  }
}
