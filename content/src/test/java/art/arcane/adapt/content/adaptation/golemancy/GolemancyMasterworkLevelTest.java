package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCapacity;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.CopperGolemState;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.ai.MobGoalsRef;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.world.LightningStrikeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class GolemancyMasterworkLevelTest {
  private static final Id SPEED = Id.minecraft("speed");

  @TempDir
  Path data;

  private SignatureBench bench;
  private MockedStatic<GolemancyRuntime> runtime;
  private final List<GolemHandle> golems = new ArrayList<>();

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillGolemancy.class));
    GolemRegistry registry = mock(GolemRegistry.class);
    when(registry.loadedOf(any(UUID.class))).thenAnswer(invocation -> {
      UUID owner = invocation.getArgument(0);
      return golems.stream().filter((GolemHandle handle) -> owner.equals(handle.owner())).toList();
    });
    when(registry.loaded()).thenAnswer(invocation -> List.copyOf(golems));
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
    runtime.when(() -> GolemancyRuntime.handle(any(EntityRef.class))).thenAnswer(invocation -> {
      EntityRef entity = invocation.getArgument(0);
      return golems.stream().filter((GolemHandle handle) -> handle.entity() == entity).findFirst();
    });
  }

  @AfterEach
  void stop() {
    runtime.close();
    bench.close();
  }

  @Test
  void anIronGolemReachesColossusAtTheLevelTheMasterworkRaisesItsOwnerTo() {
    GolemIronFrame iron = learn(GolemIronFrame.class, 4);
    GolemHandle golem = golem(GolemBody.IRON);
    assertThat(iron.colossusAvailable(golem)).isFalse();

    masterwork();

    assertThat(iron.colossusAvailable(golem)).isTrue();
  }

  @Test
  void aCopperGolemKeepsTheRaisedCarryAfterItsMasterworkedOwnerLeaves() {
    GolemCopperFrame copper = learn(GolemCopperFrame.class, 4);
    int carryAtFive = CopperFrameRules.carry(copper.getConfig().carryByLevel, 5);
    GolemHandle golem = golem(GolemBody.COPPER);
    masterwork();
    assertThat(GolemCapacity.carry(golem)).isEqualTo(carryAtFive);

    bench.adapt.post(new PlayerQuitEvent(bench.player));
    bench.platform.host().quit(bench.player);
    bench.advance(2);

    assertThat(GolemCapacity.carry(golem)).isEqualTo(carryAtFive);
  }

  @Test
  void staticOverdriveShowsItsToggleAndRunsExactlyWhenTheMasterworkRaisesCopperFrameToItsLevel() {
    GolemCopperFrame copper = adaptation(GolemCopperFrame.class);
    learn(copper, copper.getConfig().overdriveLevel - 1);
    GolemHandle golem = golem(GolemBody.COPPER);
    MobRef mob = golem.entity();

    strike(mob);
    assertThat(copper.isPlayerPreferenceVisible(owner(), GolemancyPreferences.STATIC_OVERDRIVE)).isFalse();
    assertThat(mob.hasEffect(SPEED)).isFalse();

    masterwork();
    strike(mob);

    assertThat(copper.isPlayerPreferenceVisible(owner(), GolemancyPreferences.STATIC_OVERDRIVE)).isTrue();
    assertThat(mob.hasEffect(SPEED)).isTrue();
  }

  private void strike(MobRef mob) {
    FakeEntity bolt = new FakeEntity(Id.minecraft("lightning_bolt"), mob.location());
    bench.adapt.post(new LightningStrikeEvent(bench.world, bolt, mob.location(), LightningStrikeEvent.Cause.WEATHER));
  }

  private PlayerProfile owner() {
    return AdaptApi.players().find(bench.player).orElseThrow();
  }

  private <A extends Adaptation<?>> A adaptation(Class<A> type) {
    return bench.registry.getSkill("golemancy").getAdaptations().stream()
        .filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
  }

  private void learn(Adaptation<?> adaptation, int level) {
    bench.profile.getData().getSkillLine("golemancy").setAdaptation(adaptation, level);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A adaptation = adaptation(type);
    learn(adaptation, level);
    return adaptation;
  }

  private void masterwork() {
    PlayerSkillLine line = bench.profile.getData().getSkillLine("golemancy");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(bench.profile.getData(), bench.registry.getSkill("golemancy")))
        .isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }

  private GolemHandle golem(GolemBody body) {
    GolemMob mob = bench.world.add(new GolemMob(body.entityType(), new Loc(bench.world, 4.5D, SignatureBench.Y, 0.5D)));
    bench.platform.host().track(mob);
    GolemState state = mock(GolemState.class);
    when(state.cores()).thenReturn(List.of(GolemCoreType.HARVESTER));
    when(state.body()).thenReturn(body);
    when(state.mode()).thenReturn(GolemMode.defaultFor(GolemCoreType.HARVESTER));
    when(state.owner()).thenReturn(bench.player.uuid());
    GolemHandle handle = mock(GolemHandle.class);
    Map<String, Integer> ownerLevels = new HashMap<>();
    when(handle.id()).thenReturn(UUID.randomUUID());
    when(handle.entityId()).thenReturn(mob.uuid());
    when(handle.owner()).thenReturn(bench.player.uuid());
    when(handle.entity()).thenReturn(mob);
    when(handle.state()).thenReturn(state);
    when(handle.body()).thenReturn(body);
    when(handle.core()).thenReturn(GolemCoreType.HARVESTER);
    when(handle.ownerLevel(anyString())).thenAnswer(invocation -> ownerLevels.getOrDefault(invocation.<String>getArgument(0), 0));
    doAnswer(invocation -> ownerLevels.put(invocation.getArgument(0), invocation.getArgument(1)))
        .when(handle).recordOwnerLevel(anyString(), anyInt());
    golems.add(handle);
    return handle;
  }

  /** A golem body the world can find by type, with no AI of its own. */
  private static final class GolemMob extends FakeLiving implements MobRef {
    private LivingRef target;

    private GolemMob(Id type, Loc at) {
      super(type, at);
    }

    @Override
    public LivingRef target() {
      return target;
    }

    @Override
    public void setTarget(LivingRef target) {
      this.target = target;
    }

    @Override
    public boolean isAware() {
      return true;
    }

    @Override
    public void setAware(boolean aware) {
    }

    @Override
    public boolean pathTo(Loc destination, double speed) {
      return false;
    }

    @Override
    public boolean hasPath() {
      return false;
    }

    @Override
    public void stopPathing() {
    }

    @Override
    public void lookAt(Loc target) {
    }

    @Override
    public boolean rangedAttack(LivingRef target) {
      return false;
    }

    @Override
    public boolean isPlayerCreated() {
      return true;
    }

    @Override
    public void setPlayerCreated(boolean created) {
    }

    @Override
    public int weatheringStage() {
      return 0;
    }

    @Override
    public boolean isWaxed() {
      return false;
    }

    @Override
    public void setWeathering(int stage, boolean waxed) {
    }

    @Override
    public CopperGolemState copperGolemState() {
      return CopperGolemState.IDLE;
    }

    @Override
    public void setCopperGolemState(CopperGolemState state) {
    }

    @Override
    public void setBurnsInDaylight(boolean burns) {
    }

    @Override
    public MobGoalsRef goals() {
      return null;
    }
  }
}
