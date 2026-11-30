package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class HellforgeTest {
  @TempDir
  Path data;

  private NetherBench nether;
  private MockedStatic<GolemancyRuntime> runtime;
  private FakeLiving golem;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillGolemancy.class, "golemancy");
    golem = nether.mob("iron_golem", 3D, 0.5D);
    GolemRegistry registry = mock(GolemRegistry.class);
    when(registry.ownerOf(any(EntityRef.class))).thenAnswer(invocation ->
        invocation.getArgument(0, EntityRef.class).uuid().equals(golem.uuid())
            ? Optional.of(nether.bench.player.uuid()) : Optional.empty());
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
  }

  @AfterEach
  void stop() {
    runtime.close();
    nether.close();
  }

  @Test
  void whileYouBurnYourGolemsTakeNoFire() {
    nether.learn(AbilitySlot.FIRST, 1, Hellforge.class);
    nether.bench.player.setFireTicks(100);

    assertThat(burn().isCancelled()).isTrue();
  }

  @Test
  void whileYouBurnYourGolemsHitsIgnite() {
    nether.learn(AbilitySlot.FIRST, 1, Hellforge.class);
    nether.bench.player.setFireTicks(100);
    FakeLiving zombie = nether.zombie(4D, 0.5D);

    nether.bench.adapt.post(new EntityDamageByEntityEvent(zombie, golem, golem, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 5D, false, FinalDamage.IDENTITY));
    nether.bench.advance(1);

    assertThat(zombie.fireTicks()).isPositive();
  }

  @Test
  void aColdOwnerLeavesGolemsToBurn() {
    nether.learn(AbilitySlot.FIRST, 3, Hellforge.class);

    assertThat(burn().isCancelled()).isFalse();
  }

  private EntityDamageEvent burn() {
    return nether.bench.adapt.post(new EntityDamageEvent(golem, DamageCause.FIRE, Id.minecraft("in_fire"), 4D,
        FinalDamage.IDENTITY));
  }
}
