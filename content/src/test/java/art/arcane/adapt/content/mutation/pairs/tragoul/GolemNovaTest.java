package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.PlagueNova;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LastDamage;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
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
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** TragOul leading Golemancy, second ability: Golem Nova bursts the corpses your golems leave. */
class GolemNovaTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private MockedStatic<GolemancyRuntime> runtime;
  private FakeLiving golem;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillGolemancy.class));
    golem = bench.world.add(new FakeLiving(Id.minecraft("iron_golem"), new Loc(bench.world, 3.5D, SignatureBench.Y, 3.5D)));
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.owner()).thenReturn(bench.player.uuid());
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(() -> GolemancyRuntime.handle(any(EntityRef.class))).thenReturn(Optional.of(handle));
  }

  @AfterEach
  void stop() {
    runtime.close();
    bench.close();
  }

  @Test
  void aGolemKillBurstsAtHalfYourCorpseExplosionAtTheFirstLevel() {
    bench.ability("tragoul", "golemancy", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("tragoul", "golemancy", AbilitySlot.SECOND, GolemNova.class)).isNotNull();
    bench.upgrade("tragoul", PlagueNova.class, 1);
    FakeLiving bystander = MutationKit.zombie(bench.world, 5.5D, SignatureBench.Y, 0.5D);

    golemKill(MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D));

    double full = NovaBursts.explosion().getNovaDamage(NovaBursts.explosionLevel(bench.player), 20D);
    assertThat(bystander.damageTaken()).isCloseTo(full * 0.5D, within(1.0E-9D));
  }

  @Test
  void theTopLevelBurstsAtFullDamage() {
    bench.ability("tragoul", "golemancy", AbilitySlot.SECOND, 3);
    bench.upgrade("tragoul", PlagueNova.class, 1);
    FakeLiving bystander = MutationKit.zombie(bench.world, 5.5D, SignatureBench.Y, 0.5D);

    golemKill(MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D));

    double full = NovaBursts.explosion().getNovaDamage(NovaBursts.explosionLevel(bench.player), 20D);
    assertThat(bystander.damageTaken()).isCloseTo(full, within(1.0E-9D));
  }

  @Test
  void withoutCorpseExplosionNothingBursts() {
    bench.ability("tragoul", "golemancy", AbilitySlot.SECOND, 3);
    FakeLiving bystander = MutationKit.zombie(bench.world, 5.5D, SignatureBench.Y, 0.5D);

    golemKill(MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D));

    assertThat(bystander.damageTaken()).isZero();
  }

  private void golemKill(FakeLiving victim) {
    victim.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    victim.setLastDamage(new LastDamage() {
      @Override
      public DamageCause cause() {
        return DamageCause.ENTITY_ATTACK;
      }

      @Override
      public EntityRef damager() {
        return golem;
      }

      @Override
      public double finalDamage() {
        return 10D;
      }
    });
    victim.setHealth(0D);
    bench.adapt.post(new EntityDeathEvent(victim, null, golem, golem, DamageCause.ENTITY_ATTACK, List.of(), 0));
    bench.advance(2);
  }
}
