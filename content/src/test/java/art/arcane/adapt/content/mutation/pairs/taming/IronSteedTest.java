package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.golemancy.upgraded.Forgemaster;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import java.util.Optional;
import org.mockito.MockedStatic;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Golemancy, second ability: ride your iron golem. */
class IronSteedTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillGolemancy.class, "golemancy", AbilitySlot.SECOND);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aSaddleOnYourGolemLetsYouRideIt() {
    pets.learn(1);
    pets.upgrade("golemancy", Forgemaster.class, 1);
    PetMob golem = pets.animal("iron_golem", 1.5D, 0.5D);
    try (MockedStatic<GolemancyRuntime> runtime = owned(golem)) {
      saddle(golem);

      assertThat(golem.passengers()).contains(pets.player);
    }
  }

  @Test
  void someoneElsesGolemWillNotCarryYou() {
    pets.learn(3);
    PetMob golem = pets.animal("iron_golem", 1.5D, 0.5D);

    saddle(golem);

    assertThat(golem.passengers()).isEmpty();
  }

  private void saddle(PetMob golem) {
    pets.player.holding(FakeItem.of("saddle"));
    pets.bench.adapt.post(new PlayerInteractEntityEvent(pets.player, golem, Hand.MAIN_HAND, new Vec3(0D, 0D, 0D)));
  }

  private MockedStatic<GolemancyRuntime> owned(PetMob golem) {
    GolemRegistry registry = mock(GolemRegistry.class);
    when(registry.ownerOf(golem)).thenReturn(Optional.of(pets.player.uuid()));
    MockedStatic<GolemancyRuntime> runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
    return runtime;
  }
}
