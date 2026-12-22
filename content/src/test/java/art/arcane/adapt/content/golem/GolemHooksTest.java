package art.arcane.adapt.content.golem;

import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.mockito.MockedStatic;
import art.arcane.adapt.content.adaptation.golemancy.BreakerRules;
import art.arcane.adapt.content.golem.gui.GolemGui;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class GolemHooksTest extends AdaptTestBase {
  @Test
  void aToolBonusClampsNegativesAndNoneIsEmpty() {
    BreakerRules.ToolBonus bonus = new BreakerRules.ToolBonus(-2, -1);

    assertThat(bonus).isEqualTo(BreakerRules.ToolBonus.NONE);
  }

  @Test
  void aTemporaryCompanionIsRefusedWhenExpiredOrInvalid() {
    MobRef mob = GolemTestEntities.mob("zombie");
    lenient().when(mob.isValid()).thenReturn(true);
    lenient().when(mob.isDead()).thenReturn(false);
    UUID owner = UUID.randomUUID();

    assertThat(GolemancyRuntime.registerTemporaryCompanion(mob, owner, System.currentTimeMillis() - 1)).isFalse();
    when(mob.isValid()).thenReturn(false);
    assertThat(GolemancyRuntime.registerTemporaryCompanion(mob, owner, System.currentTimeMillis() + 60_000L)).isFalse();
    assertThat(TemporaryCompanions.registered(mob)).isFalse();
  }

  @Test
  void aTemporaryCompanionRegistersOnceAndRefusesAnotherOwner() {
    MobRef mob = GolemTestEntities.mob("zombie");
    lenient().when(mob.isValid()).thenReturn(true);
    lenient().when(mob.isDead()).thenReturn(false);
    UUID owner = UUID.randomUUID();
    long until = System.currentTimeMillis() + 60_000L;
    AdaptScheduler scheduler = mock(AdaptScheduler.class);
    lenient().when(scheduler.runEntity(any(MobRef.class), any(Runnable.class), anyLong(), any(Runnable.class))).thenReturn(true);
    try (MockedStatic<AdaptApi> api = mockStatic(AdaptApi.class)) {
      api.when(AdaptApi::scheduler).thenReturn(scheduler);
      assertThat(GolemancyRuntime.registerTemporaryCompanion(mob, owner, until)).isTrue();
      assertThat(TemporaryCompanions.registered(mob)).isTrue();
      assertThat(GolemancyRuntime.registerTemporaryCompanion(mob, owner, until)).isTrue();
      assertThat(GolemancyRuntime.registerTemporaryCompanion(mob, UUID.randomUUID(), until)).isFalse();
    } finally {
      TemporaryCompanions.clear();
    }
    assertThat(TemporaryCompanions.registered(mob)).isFalse();
  }

  @Test
  void assignJobSavesThePlanOnABreakerAndRefusesUnknownKindsOtherCoresAndASecondJob() {
    Id kind = Id.of("adapt", "test_job");
    MobRef body = GolemTestEntities.golem(GolemBody.IRON);
    lenient().when(body.isValid()).thenReturn(true);
    GolemHandle breaker = jobHandle(body, GolemCoreType.BREAKER);
    GolemHandle guardian = jobHandle(GolemTestEntities.golem(GolemBody.IRON), GolemCoreType.GUARDIAN);
    GolemJob job = job(kind);
    AdaptScheduler scheduler = mock(AdaptScheduler.class);
    lenient().when(scheduler.runEntity(any(MobRef.class), any(Runnable.class), anyLong(), any(Runnable.class))).thenReturn(true);
    try (MockedStatic<AdaptApi> api = mockStatic(AdaptApi.class)) {
      api.when(AdaptApi::scheduler).thenReturn(scheduler);
      assertThat(GolemancyRuntime.assignJob(breaker, job)).isFalse();

      Subscription registered = GolemancyRuntime.jobKind(kind, (String plan) -> job(kind));
      try {
        assertThat(GolemancyRuntime.assignJob(guardian, job)).isFalse();
        assertThat(GolemancyRuntime.assignJob(breaker, job)).isTrue();
        assertThat(body.data().get(DataKey.of(Id.of("adapt", "golem_job_plan"), DataCodecs.STRING))).isEqualTo("plan");
        assertThat(GolemancyRuntime.assignJob(breaker, job)).isFalse();

        assertThat(GolemancyRuntime.cancelJob(breaker)).isTrue();
        assertThat(body.data().has(DataKey.of(Id.of("adapt", "golem_job_plan"), DataCodecs.STRING))).isFalse();
      } finally {
        registered.cancel();
      }
      assertThat(GolemancyRuntime.assignJob(breaker, job)).isFalse();
    }
  }

  private static GolemHandle jobHandle(MobRef body, GolemCoreType core) {
    GolemHandle handle = mock(GolemHandle.class);
    GolemState state = mock(GolemState.class);
    lenient().when(state.cores()).thenReturn(List.of(core));
    lenient().when(handle.state()).thenReturn(state);
    lenient().when(handle.entity()).thenReturn(body);
    lenient().when(handle.id()).thenReturn(UUID.randomUUID());
    return handle;
  }

  private static GolemJob job(Id kind) {
    return new GolemJob() {
      @Override
      public Id kind() {
        return kind;
      }

      @Override
      public String save() {
        return "plan";
      }

      @Override
      public boolean step(GolemHandle golem, PlayerRef owner) {
        return true;
      }
    };
  }

  @Test
  void anEquipRuleIsAddedAndRemoved() {
    Id source = Id.of("adapt", "test_rule");
    GolemGui.contributeEquipRule(source, (golem, slot, item) -> true);
    assertThat(GolemEquipRule.RULES).containsKey(source);

    GolemEquipRule.remove(source);

    assertThat(GolemEquipRule.RULES).doesNotContainKey(source);
  }
}
