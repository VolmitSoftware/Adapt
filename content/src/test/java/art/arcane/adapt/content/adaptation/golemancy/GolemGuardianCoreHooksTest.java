package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMastery;
import art.arcane.adapt.content.golem.GolemMode;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class GolemGuardianCoreHooksTest {
  @Test
  void defendsOwnerIsAnAwakeFollowingGuardian() {
    GolemHandle golem = mock(GolemHandle.class);
    when(golem.mode()).thenReturn(GolemMode.FOLLOW);
    try (MockedStatic<GolemMastery> mastery = mockStatic(GolemMastery.class)) {
      mastery.when(() -> GolemMastery.cores(golem)).thenReturn(List.of(GolemCoreType.GUARDIAN));

      assertThat(GolemGuardianCore.defendsOwner(golem)).isTrue();

      when(golem.mode()).thenReturn(GolemMode.WORK);
      assertThat(GolemGuardianCore.defendsOwner(golem)).isFalse();

      when(golem.mode()).thenReturn(GolemMode.FOLLOW);
      when(golem.isDormant()).thenReturn(true);
      assertThat(GolemGuardianCore.defendsOwner(golem)).isFalse();
    }
  }
}
