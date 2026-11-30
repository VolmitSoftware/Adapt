package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.event.entity.EntityLungeEvent;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Kinetics, third ability: Trail Lunge homes a lunge onto trailed prey. */
class TrailLungeTest {
  @TempDir
  Path data;

  private HunterBench hunter;
  private StalkersTrail trail;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "kinetics", SkillKinetics.class);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aLungeAtTrailedPreyCarriesYouTowardIt() {
    learn(1);
    wound(hunter.zombie(0.5D, 5.5D));

    lunge();

    assertThat(hunter.bench.player.velocity().z()).isGreaterThan(0.5D);
  }

  @Test
  void theTopLevelReachesFartherPrey() {
    learn(3);
    wound(hunter.zombie(0.5D, 9.5D));

    lunge();

    assertThat(hunter.bench.player.velocity().z()).isGreaterThan(0.5D);
  }

  @Test
  void preyBehindYouIsNotChased() {
    learn(3);
    wound(hunter.zombie(0.5D, -5.5D));

    lunge();

    assertThat(hunter.bench.player.velocity()).isEqualTo(Vec3.ZERO);
  }

  private void learn(int level) {
    hunter.learn(AbilitySlot.THIRD, level);
    trail = hunter.bench.upgrade("hunter", StalkersTrail.class, 1);
  }

  private void wound(HunterMob prey) {
    trail.wounds.mark(hunter.bench.player, prey, 200L, 32D, 64);
  }

  private void lunge() {
    hunter.bench.adapt.post(new EntityLungeEvent(hunter.bench.player, 1));
  }
}
