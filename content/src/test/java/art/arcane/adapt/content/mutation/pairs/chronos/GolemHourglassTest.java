package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.ChronosHourglassGuard;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Chronos leading Golemancy, third ability: Golem Hourglass keeps your golem from a killing blow. */
class GolemHourglassTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private MockedStatic<GolemancyRuntime> runtime;
  private FakeLiving golem;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillGolemancy.class));
    golem = bench.world.add(new FakeLiving(Id.minecraft("iron_golem"), new Loc(bench.world, 3.5D, SignatureBench.Y, 0.5D)));
    GolemRegistry registry = mock(GolemRegistry.class);
    when(registry.ownerOf(any())).thenReturn(Optional.empty());
    when(registry.ownerOf(golem)).thenReturn(Optional.of(bench.player.uuid()));
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
  }

  @AfterEach
  void stop() {
    runtime.close();
    bench.close();
  }

  @Test
  void aKillingBlowLeavesTheGolemStandingAndSlowsTheAttacker() {
    bench.ability("chronos", "golemancy", AbilitySlot.THIRD, 1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 5.5D, SignatureBench.Y, 0.5D);

    EntityDamageByEntityEvent hit = strike(zombie);
    bench.advance(1);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(golem.health()).isEqualTo(4D);
    assertThat(zombie.hasEffect(ChronosHourglassGuard.SLOWNESS)).isTrue();
  }

  @Test
  void eachGolemIsSavedOncePerCooldown() {
    bench.ability("chronos", "golemancy", AbilitySlot.THIRD, 3);
    FakeLiving zombie = MutationKit.zombie(bench.world, 5.5D, SignatureBench.Y, 0.5D);

    assertThat(strike(zombie).isCancelled()).isTrue();
    assertThat(strike(zombie).isCancelled()).isFalse();
  }

  @Test
  void aGolemOfAPlayerWithoutTheAbilityFalls() {
    bench.kit.mutate("chronos", "golemancy");
    FakeLiving zombie = MutationKit.zombie(bench.world, 5.5D, SignatureBench.Y, 0.5D);

    assertThat(strike(zombie).isCancelled()).isFalse();
  }

  private EntityDamageByEntityEvent strike(FakeLiving attacker) {
    return bench.adapt.post(new EntityDamageByEntityEvent(golem, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 500D, false, FinalDamage.IDENTITY));
  }
}
