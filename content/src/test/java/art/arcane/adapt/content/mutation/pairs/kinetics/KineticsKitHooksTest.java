package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.kinetics.KineticsWindburst;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.MaceSmash;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class KineticsKitHooksTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private Adaptation<?> owner;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("KitHooks", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillKinetics.class));
    adapt.join(player);
    owner = adapt.core().getAdaptServer().getSkillRegistry().getSkill("kinetics").getAdaptations().stream()
        .filter(KineticsWindburst.class::isInstance).findFirst().orElseThrow();
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void smashListenersGetTheSmashedCreaturesPlace() {
    Id key = Id.adapt("test/kit_smash");
    List<Loc> heard = new ArrayList<>();
    KineticsKit.onSmash(key, (PlayerRef p, Loc at) -> heard.add(at));
    try {
      player.holding(FakeItem.tool("mace", 500));
      FakeLiving target = mob(2.5D, 61D);

      adapt.post(new EntityAttemptSmashAttackEvent(player, target, player.inventory().mainHand(), true, UseResult.DEFAULT));

      assertThat(heard).hasSize(1);
      assertThat(heard.get(0).x()).isCloseTo(2.5D, within(1.0E-9D));
    } finally {
      KineticsKit.onSmash(key, (PlayerRef p, Loc at) -> { });
    }
  }

  @Test
  void onlyAMaceOrADeclaredSmasherCounts() {
    FakeLiving target = mob(2.5D, 61D);
    player.holding(FakeItem.tool("iron_sword", 250));
    EntityAttemptSmashAttackEvent sword = new EntityAttemptSmashAttackEvent(player, target,
        player.inventory().mainHand(), true, UseResult.DEFAULT);
    PlayerRef plain = KineticsKit.smasher(sword);
    PlayerRef declared = KineticsKit.asSmasher(() -> KineticsKit.smasher(sword));
    PlayerRef after = KineticsKit.smasher(sword);
    player.holding(FakeItem.tool("mace", 500));
    EntityAttemptSmashAttackEvent mace = new EntityAttemptSmashAttackEvent(player, target,
        player.inventory().mainHand(), true, UseResult.DEFAULT);
    EntityAttemptSmashAttackEvent denied = new EntityAttemptSmashAttackEvent(player, target,
        player.inventory().mainHand(), true, UseResult.DENY);

    assertThat(plain).isNull();
    assertThat(declared).isSameAs(player);
    assertThat(after).isNull();
    assertThat(KineticsKit.smasher(mace)).isSameAs(player);
    assertThat(KineticsKit.asSmasher(() -> KineticsKit.smasher(denied))).isNull();
  }

  @Test
  void aSmashPostedAsADeclaredSmasherReachesSmashListenersWithAnyWeapon() {
    Id key = Id.adapt("test/kit_declared_smash");
    List<PlayerRef> heard = new ArrayList<>();
    KineticsKit.onSmash(key, (PlayerRef p, Loc at) -> heard.add(p));
    try {
      FakeLiving target = mob(2.5D, 61D);
      player.holding(FakeItem.tool("iron_sword", 250));

      MaceSmash.post(player, target, player.inventory().mainHand());
      assertThat(heard).isEmpty();

      EntityAttemptSmashAttackEvent posted = KineticsKit.asSmasher(
          () -> MaceSmash.post(player, target, player.inventory().mainHand()));

      assertThat(heard).containsExactly(player);
      assertThat(posted.target()).isSameAs(target);
    } finally {
      KineticsKit.onSmash(key, (PlayerRef p, Loc at) -> { });
    }
  }

  @Test
  void golemsAreTheAwakeOwnGolemsInReachNearestFirst() {
    List<GolemHandle> handles = new ArrayList<>();
    MobRef near = golem(handles, 2.5D, false);
    MobRef nearer = golem(handles, 1.5D, false);
    golem(handles, 1D, true);
    golem(handles, 20.5D, false);
    GolemRegistry registry = mock(GolemRegistry.class);
    when(registry.loadedOf(player.uuid())).thenReturn(handles);
    try (MockedStatic<GolemancyRuntime> runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS)) {
      runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));

      assertThat(LanceRally.golems(player, 8D, 16)).containsExactly(nearer, near);
      assertThat(LanceRally.golems(player, 8D, 1)).containsExactly(nearer);
    }
  }

  @Test
  void arcToLaunchesUpAndTowardTheTarget() {
    FakeLiving mover = mob(0.5D, 61D);
    Loc target = new Loc(platform.world(), 8.5D, 61D, 0.5D);

    boolean launched = KineticsKit.arcTo(owner, mover, () -> target, 2D, 1D, (Loc next) -> true);

    assertThat(launched).isTrue();
    assertThat(mover.velocity().y()).isGreaterThan(0D);
    assertThat(mover.velocity().x()).isGreaterThan(0D);
    double ticks = KineticsKit.flightTicks(mover.velocity().y(), 61D, 61D);
    assertThat(mover.velocity().x() * Math.ceil(ticks)).isCloseTo(8D, within(0.5D));
  }

  @Test
  void arcToRefusesWithoutATargetOrWhenTheFirstStepIsRefused() {
    FakeLiving mover = mob(0.5D, 61D);
    Loc target = new Loc(platform.world(), 8.5D, 61D, 0.5D);

    assertThat(KineticsKit.arcTo(owner, mover, () -> null, 2D, 1D, (Loc next) -> true)).isFalse();
    assertThat(KineticsKit.arcTo(owner, mover, () -> target, 2D, 1D, (Loc next) -> false)).isFalse();
    assertThat(mover.velocity().lengthSquared()).isZero();
  }

  @Test
  void flightTicksCoverTheRiseAndTheFall() {
    double rise = Math.sqrt(2D * KineticsKit.GRAVITY * 2D);

    assertThat(KineticsKit.flightTicks(rise, 61D, 61D)).isCloseTo(2D * rise / KineticsKit.GRAVITY, within(1.0E-9D));
    assertThat(KineticsKit.flightTicks(0D, 63D, 61D)).isCloseTo(Math.sqrt(2D * 2D / KineticsKit.GRAVITY), within(1.0E-9D));
  }

  private MobRef golem(List<GolemHandle> handles, double x, boolean dormant) {
    MobRef body = mock(MobRef.class);
    when(body.uuid()).thenReturn(UUID.randomUUID());
    when(body.isValid()).thenReturn(true);
    when(body.location()).thenReturn(new Loc(platform.world(), x, 61D, 0.5D));
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.entity()).thenReturn(body);
    when(handle.isDormant()).thenReturn(dormant);
    handles.add(handle);
    return body;
  }

  private FakeLiving mob(double x, double y) {
    FakeLiving living = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), x, y, 0.5D));
    living.trait(EntityTrait.MONSTER);
    return platform.world().add(living);
  }
}
