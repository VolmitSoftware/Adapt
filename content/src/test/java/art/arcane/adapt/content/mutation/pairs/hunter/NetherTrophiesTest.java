package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.skill.SkillNether;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Nether, second ability: Nether Trophies adds rare drops to clean Nether kills. */
class NetherTrophiesTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "nether", SkillNether.class);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void cleanBlazeKillsDropBlazeRods() {
    hunter.learn(AbilitySlot.SECOND, 3);
    hunter.bench.upgrade("hunter", StalkersTrail.class, 1);
    hunter.bench.player.setSneaking(true);

    assertThat(rareFrom("blaze", "blaze_rod")).isPositive();
  }

  @Test
  void zombiesDropNothingRare() {
    hunter.learn(AbilitySlot.SECOND, 3);
    hunter.bench.upgrade("hunter", StalkersTrail.class, 1);
    hunter.bench.player.setSneaking(true);

    assertThat(rareFrom("zombie", "blaze_rod")).isZero();
  }

  @Test
  void anUncleanKillDropsNothingRare() {
    hunter.learn(AbilitySlot.SECOND, 3);
    hunter.bench.upgrade("hunter", StalkersTrail.class, 1);

    assertThat(rareFrom("ghast", "ghast_tear")).isZero();
  }

  private int rareFrom(String type, String rare) {
    for (int i = 0; i < 60; i++) {
      hunter.kill(hunter.mob(type, 0.5D, 2.5D));
    }
    return hunter.count(rare);
  }
}
