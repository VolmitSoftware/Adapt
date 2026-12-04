package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.golemancy.GolemAnimusBinding;
import art.arcane.adapt.content.adaptation.golemancy.upgraded.Forgemaster;
import art.arcane.adapt.content.adaptation.tragoul.ServantTestRaise;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.item.GolemItems;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** TragOul leading Golemancy, third ability: Raised by Iron sends a servant to the golem you look at. */
class RaisedByIronTest {
  private MockedStatic<GolemancyRuntime> runtime;
  private FakeLiving golem;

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
    golem = bench.world.add(new FakeLiving(Id.minecraft("iron_golem"), new Loc(bench.world, 0.5D, SignatureBench.Y, 20.5D)));
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.owner()).thenReturn(bench.player.uuid());
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(() -> GolemancyRuntime.handle(any(EntityRef.class))).thenAnswer(invocation ->
        invocation.getArgument(0) == golem ? Optional.of(handle) : Optional.empty());
  }

  @AfterEach
  void closeRuntime() {
    runtime.close();
  }

  @Test
  void aServantRaisedWithTheCrookRisesBesideTheGolemYouLookAt() {
    bench.ability("tragoul", "golemancy", AbilitySlot.THIRD, 1);
    bench.upgrade("golemancy", Forgemaster.class, 1);
    assertThat(bench.handler("tragoul", "golemancy", AbilitySlot.THIRD, RaisedByIron.class)).isNotNull();

    ServantTestRaise.ServantTestMob servant = servants.raise(GolemItems.crook());

    assertThat(servant.location().z()).isBetween(18D, 20D);
  }

  @Test
  void aGolemPastTheReachIsOutOfTouch() {
    bench.ability("tragoul", "golemancy", AbilitySlot.THIRD, 1);
    bench.upgrade("golemancy", Forgemaster.class, 1);
    golem.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, 30.5D));

    ServantTestRaise.ServantTestMob servant = servants.raise(GolemItems.crook());

    assertThat(servant.location().z()).isLessThan(2D);
  }

  @Test
  void itNamesAnimusBindingAsWhatItNeeds() {
    bench.ability("tragoul", "golemancy", AbilitySlot.THIRD, 1);

    assertThat(bench.handler("tragoul", "golemancy", AbilitySlot.THIRD, RaisedByIron.class).getRequired())
        .contains(GolemAnimusBinding.ID);
  }

  @Test
  void withoutTheCrookTheServantRisesAtYourFeet() {
    bench.ability("tragoul", "golemancy", AbilitySlot.THIRD, 3);

    ServantTestRaise.ServantTestMob servant = servants.raise(FakeItem.of("stick"));

    assertThat(servant.location().z()).isLessThan(2D);
  }
}
