package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Architect leading Golemancy, first ability: Mason's Golem makes golems you build tougher. */
class MasonsGolemTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "golemancy", SkillGolemancy.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aGolemYouBuiltTakesLessDamage() {
    rig.learn(AbilitySlot.FIRST, 1, MasonsGolem.class);
    rig.place(5, SignatureBench.Y + 2, 5, "carved_pumpkin");
    RigMob golem = golem();

    rig.bench.adapt.post(new CreatureSpawnEvent(golem, golem.location(), CreatureSpawnEvent.Reason.BUILD_IRONGOLEM));
    rig.bench.advance(1);
    EntityDamageEvent hit = rig.bench.adapt.post(new EntityDamageEvent(golem, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 10D, FinalDamage.IDENTITY));

    assertThat(hit.damage()).isEqualTo(9D);
  }

  @Test
  void aBuiltGolemMarkedAsFarmedStillWakesBoundToItsBuilder() {
    rig.learn(AbilitySlot.FIRST, 3, MasonsGolem.class);
    rig.place(5, SignatureBench.Y + 2, 5, "carved_pumpkin");
    RigMob golem = golem();
    MobOrigin.record(golem, CreatureSpawnEvent.Reason.BUILD_SNOWMAN);

    rig.bench.adapt.post(new CreatureSpawnEvent(golem, golem.location(), CreatureSpawnEvent.Reason.BUILD_SNOWMAN));
    rig.bench.advance(1);

    assertThat(golem.data().get(DataKey.adapt("masons-golem-builder", DataCodecs.STRING)))
        .isEqualTo(rig.bench.player.uuid().toString());
  }

  @Test
  void aGolemStillJoiningTheWorldAtItsSpawnEventWakesBoundOnceItJoins() {
    rig.learn(AbilitySlot.FIRST, 3, MasonsGolem.class);
    rig.place(5, SignatureBench.Y + 2, 5, "carved_pumpkin");
    RigMob golem = golem();
    golem.setValid(false);

    rig.bench.adapt.post(new CreatureSpawnEvent(golem, golem.location(), CreatureSpawnEvent.Reason.BUILD_SNOWMAN));
    golem.setValid(true);
    rig.bench.advance(1);

    assertThat(golem.data().get(DataKey.adapt("masons-golem-builder", DataCodecs.STRING)))
        .isEqualTo(rig.bench.player.uuid().toString());
  }

  @Test
  void aBuiltGolemThatCannotBeBoundSaysWhy() {
    rig.learn(AbilitySlot.FIRST, 3, MasonsGolem.class);
    rig.place(5, SignatureBench.Y + 2, 5, "carved_pumpkin");
    RigMob golem = golem();
    GolemRegistry registry = mock(GolemRegistry.class);
    when(registry.bindBlock(any(), any(), any(), any())).thenReturn(Optional.of(GolemRegistry.BindBlock.OWNER_DATA_UNAVAILABLE));
    try (MockedStatic<GolemancyRuntime> runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS)) {
      runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));

      rig.bench.adapt.post(new CreatureSpawnEvent(golem, golem.location(), CreatureSpawnEvent.Reason.BUILD_IRONGOLEM));
      rig.bench.advance(1);
    }

    assertThat(rig.bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("roster"));
    verify(registry, never()).bind(any(), any(), any(), any());
  }

  @Test
  void aGolemSomeoneElseBuiltIsUnchanged() {
    rig.learn(AbilitySlot.FIRST, 3, MasonsGolem.class);
    rig.block(5, SignatureBench.Y + 2, 5, "carved_pumpkin");
    RigMob golem = golem();

    rig.bench.adapt.post(new CreatureSpawnEvent(golem, golem.location(), CreatureSpawnEvent.Reason.BUILD_IRONGOLEM));
    rig.bench.advance(1);
    EntityDamageEvent hit = rig.bench.adapt.post(new EntityDamageEvent(golem, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 10D, FinalDamage.IDENTITY));

    assertThat(hit.damage()).isEqualTo(10D);
  }

  private RigMob golem() {
    return rig.bench.world.add(new RigMob(Id.minecraft("iron_golem"), new Loc(rig.bench.world, 5.5D, SignatureBench.Y, 5.5D)));
  }
}
