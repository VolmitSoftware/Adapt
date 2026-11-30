package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.content.adaptation.tragoul.TragoulBlood;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.testkit.FakeLiving;

import java.util.ArrayList;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class HellfireBurialTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillTragOul.class, "tragoul");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aMobBurningToDeathNearYouFillsTheReservoir() {
    nether.learn(AbilitySlot.THIRD, 1, HellfireBurial.class);
    CrimsonTide tide = nether.bench.upgrade("tragoul", CrimsonTide.class, 3);

    die(DamageCause.LAVA, 3D);

    assertThat(TragoulBlood.blood(tide, nether.bench.player)).isEqualTo(2D);
  }

  @Test
  void theTopLevelStoresTwoHearts() {
    nether.learn(AbilitySlot.THIRD, 3, HellfireBurial.class);
    CrimsonTide tide = nether.bench.upgrade("tragoul", CrimsonTide.class, 3);

    die(DamageCause.FIRE_TICK, 3D);

    assertThat(TragoulBlood.blood(tide, nether.bench.player)).isEqualTo(4D);
  }

  @Test
  void otherDeathsStoreNothing() {
    nether.learn(AbilitySlot.THIRD, 3, HellfireBurial.class);
    CrimsonTide tide = nether.bench.upgrade("tragoul", CrimsonTide.class, 3);

    die(DamageCause.ENTITY_ATTACK, 3D);
    die(DamageCause.LAVA, 20D);

    assertThat(TragoulBlood.blood(tide, nether.bench.player)).isZero();
  }

  private void die(DamageCause cause, double x) {
    FakeLiving zombie = nether.zombie(x, 0.5D);
    zombie.setDead(true);
    nether.bench.adapt.post(new EntityDeathEvent(zombie, null, null, null, cause, new ArrayList<>(), 0));
  }
}
