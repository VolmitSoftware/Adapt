package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.skill.SkillTaming;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Taming, third ability: Trophy Treats feeds wolves at a clean kill. */
class TrophyTreatsTest {
  @TempDir
  Path data;

  private HunterBench hunter;
  private HunterMob wolf;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "taming", SkillTaming.class);
    wolf = hunter.pet(3.5D, 2.5D);
    wolf.setHealth(10D);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aCleanKillHealsAWolfByEight() {
    hunter.learn(AbilitySlot.THIRD, 1);
    hunter.bench.upgrade("hunter", StalkersTrail.class, 1);
    hunter.bench.player.setSneaking(true);

    hunter.kill(hunter.zombie(0.5D, 2.5D));
    hunter.bench.advance(1);

    assertThat(wolf.health()).isEqualTo(18D);
    assertThat(wolf.hasEffect(HunterKit.STRENGTH)).isTrue();
  }

  @Test
  void theTopLevelStopsAtFullHealth() {
    hunter.learn(AbilitySlot.THIRD, 3);
    hunter.bench.upgrade("hunter", StalkersTrail.class, 1);
    hunter.bench.player.setSneaking(true);

    hunter.kill(hunter.zombie(0.5D, 2.5D));
    hunter.bench.advance(1);

    assertThat(wolf.health()).isEqualTo(20D);
  }

  @Test
  void anUncleanKillFeedsNobody() {
    hunter.learn(AbilitySlot.THIRD, 3);
    hunter.bench.upgrade("hunter", StalkersTrail.class, 1);

    hunter.kill(hunter.zombie(0.5D, 2.5D));
    hunter.bench.advance(1);

    assertThat(wolf.health()).isEqualTo(10D);
  }
}
