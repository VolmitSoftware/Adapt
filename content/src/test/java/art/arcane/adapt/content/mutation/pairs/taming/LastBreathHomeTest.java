package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.golemancy.upgraded.GrandOverseer;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.golem.GolemAnchor;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import java.util.List;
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

/** Taming leading Golemancy, third ability: saved pets go to a golem home. */
class LastBreathHomeTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillGolemancy.class, "golemancy", AbilitySlot.THIRD);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aSavedPetGoesToTheGolemsHomeAndHeals() {
    pets.learn(1);
    pets.upgrade("taming", BloodBond.class, 1);
    pets.upgrade("golemancy", GrandOverseer.class, 1);
    try (MockedStatic<GolemancyRuntime> runtime = golemHomeAt(30, 60, 0)) {
      PetMob wolf = savedWolf();
      pets.bench.advance(5);
      assertThat(wolf.location().x()).isEqualTo(30.5D);

      pets.bench.advance(220);
      assertThat(wolf.health()).isGreaterThan(5D);
    }
  }

  @Test
  void withoutAGolemThePetStaysBesideYou() {
    pets.learn(3);
    pets.upgrade("taming", BloodBond.class, 1);
    pets.upgrade("golemancy", GrandOverseer.class, 1);

    PetMob wolf = savedWolf();
    pets.bench.advance(5);

    assertThat(wolf.location().distance(pets.player.location())).isLessThan(3D);
  }

  private MockedStatic<GolemancyRuntime> golemHomeAt(int x, int y, int z) {
    PetMob body = pets.animal("iron_golem", 10.5D, 0.5D);
    GolemState state = mock(GolemState.class);
    when(state.home()).thenReturn(GolemAnchor.of(pets.bench.world.uid(), x, y, z));
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.entity()).thenReturn(body);
    when(handle.state()).thenReturn(state);
    GolemRegistry registry = mock(GolemRegistry.class);
    when(registry.loadedOf(pets.player.uuid())).thenReturn(List.of(handle));
    MockedStatic<GolemancyRuntime> runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
    return runtime;
  }

  private PetMob savedWolf() {
    PetMob wolf = pets.wolf(5.5D, 0.5D);
    wolf.setHealth(2D);
    pets.bench.adapt.post(new EntityDamageEvent(wolf, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 10D,
        FinalDamage.IDENTITY));
    return wolf;
  }
}
