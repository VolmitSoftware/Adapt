package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.testkit.FakeLiving;

import java.util.ArrayList;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class WitherRecruitTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillGolemancy.class, "golemancy");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aMissedRollRaisesNothing() {
    WitherRecruit ability = nether.learn(AbilitySlot.THIRD, 3, WitherRecruit.class);
    ability.getConfig().chanceByLevel = new double[]{0D, 0D, 0D};

    kill("wither_skeleton");

    assertThat(ability.recruit(nether.bench.player)).isNull();
  }

  @Test
  void otherKillsRaiseNothing() {
    WitherRecruit ability = nether.learn(AbilitySlot.THIRD, 3, WitherRecruit.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    int before = nether.bench.world.entities().size();

    kill("zombie");

    assertThat(nether.bench.world.entities()).hasSize(before + 1);
    assertThat(ability.recruit(nether.bench.player)).isNull();
  }

  private void kill(String type) {
    FakeLiving victim = nether.mob(type, 3D, 0.5D);
    victim.setDead(true);
    nether.bench.adapt.post(new EntityDeathEvent(victim, nether.bench.player, nether.bench.player, nether.bench.player,
        DamageCause.ENTITY_ATTACK, new ArrayList<>(), 0));
  }
}
