package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.golemancy.GolemAnimusBinding;
import art.arcane.adapt.content.adaptation.golemancy.upgraded.Forgemaster;
import art.arcane.adapt.content.adaptation.tragoul.ServantTestRaise;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.minion.ServantOrder;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.mockito.MockedStatic;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** TragOul leading Golemancy, third ability: Raised by Iron posts a servant beside the working golem you look at. */
class RaisedByIronTest {
  private MockedStatic<GolemancyRuntime> runtime;
  private FakeLiving golem;
  private GolemMode mode = GolemMode.WORK;
  private UUID owner;

  @TempDir
  Path data;

  private SignatureBench bench;
  private ServantBench servants;

  @AfterEach
  void stop() {
    bench.close();
  }

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillGolemancy.class));
    servants = new ServantBench(bench);
    golem = bench.world.add(new FakeLiving(Id.minecraft("iron_golem"), new Loc(bench.world, 0.5D, SignatureBench.Y, 12.5D)));
    owner = bench.player.uuid();
    GolemState state = mock(GolemState.class);
    when(state.mode()).thenAnswer(invocation -> mode);
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.owner()).thenAnswer(invocation -> owner);
    when(handle.state()).thenReturn(state);
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(() -> GolemancyRuntime.handle(any(EntityRef.class))).thenAnswer(invocation ->
        invocation.getArgument(0) == golem ? Optional.of(handle) : Optional.empty());
  }

  @AfterEach
  void closeRuntime() {
    runtime.close();
  }

  @Test
  void aServantRaisedLookingAtYourWorkingGolemRisesBesideItAndHolds() {
    learn(1);
    assertThat(bench.handler("tragoul", "golemancy", AbilitySlot.THIRD, RaisedByIron.class)).isNotNull();

    ServantTestRaise.ServantTestMob servant = servants.raise(FakeItem.empty());

    assertThat(servant.location().z()).isBetween(10D, 12D);
    assertThat(servants.pack.order(servant).mode()).isEqualTo(ServantOrder.Mode.HOLD);
  }

  @Test
  void aStayingGolemAlsoTakesTheServant() {
    learn(1);
    mode = GolemMode.STAY;

    ServantTestRaise.ServantTestMob servant = servants.raise(FakeItem.empty());

    assertThat(servant.location().z()).isBetween(10D, 12D);
  }

  @Test
  void aFollowingGolemIsLookedPastAndTheServantFollowsYou() {
    learn(3);
    mode = GolemMode.FOLLOW;

    ServantTestRaise.ServantTestMob servant = servants.raise(FakeItem.empty());

    assertThat(servant.location().z()).isLessThan(2D);
    assertThat(servants.pack.order(servant).mode()).isNotEqualTo(ServantOrder.Mode.HOLD);
  }

  @Test
  void aGolemPastTheReachIsOutOfTouch() {
    learn(1);
    golem.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, 36.5D));

    ServantTestRaise.ServantTestMob servant = servants.raise(FakeItem.empty());

    assertThat(servant.location().z()).isLessThan(2D);
  }

  @Test
  void aWorkingGolemRightBesideYouDoesNotTakeTheServant() {
    learn(3);
    golem.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, 3.5D));

    ServantTestRaise.ServantTestMob servant = servants.raise(FakeItem.empty());

    assertThat(servant.location().z()).isLessThan(2D);
    assertThat(servants.pack.order(servant).mode()).isNotEqualTo(ServantOrder.Mode.HOLD);
  }

  @Test
  void someoneElsesGolemDoesNotCount() {
    learn(3);
    owner = UUID.randomUUID();

    ServantTestRaise.ServantTestMob servant = servants.raise(FakeItem.empty());

    assertThat(servant.location().z()).isLessThan(2D);
  }

  @Test
  void itNamesAnimusBindingAsWhatItNeeds() {
    bench.ability("tragoul", "golemancy", AbilitySlot.THIRD, 1);

    assertThat(bench.handler("tragoul", "golemancy", AbilitySlot.THIRD, RaisedByIron.class).getRequired())
        .contains(GolemAnimusBinding.ID);
  }

  @Test
  void notLookingAtAGolemTheServantRisesAtYourFeet() {
    learn(3);
    golem.moveTo(new Loc(bench.world, 12.5D, SignatureBench.Y, 0.5D));

    ServantTestRaise.ServantTestMob servant = servants.raise(FakeItem.empty());

    assertThat(servant.location().z()).isLessThan(2D);
    assertThat(servant.location().x()).isLessThan(2D);
  }

  private void learn(int level) {
    bench.ability("tragoul", "golemancy", AbilitySlot.THIRD, level);
    bench.upgrade("golemancy", Forgemaster.class, 1);
  }
}
