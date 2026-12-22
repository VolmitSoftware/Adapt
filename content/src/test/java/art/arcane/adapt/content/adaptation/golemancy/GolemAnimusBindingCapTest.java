package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GolemAnimusBindingCapTest {
  @Test
  void exemptGolemsLeaveTheLevelCapButTheHardCapStillCountsThem() {
    assertThat(GolemAnimusBinding.countedGolems(3, 0, 3, 10)).isEqualTo(3);
    assertThat(GolemAnimusBinding.countedGolems(3, 2, 3, 10)).isEqualTo(1);
    assertThat(GolemAnimusBinding.countedGolems(3, 9, 3, 10)).isZero();
    assertThat(GolemAnimusBinding.countedGolems(10, 8, 3, 10)).isEqualTo(3);
  }

  @Test
  void extraCapSubscriptionsCancel() {
    Subscription subscription = GolemAnimusBinding.extraCap((PlayerRef owner, GolemHandle golem) -> 1);

    subscription.cancel();
    subscription.cancel();

    assertThat(subscription).isNotNull();
  }
}
