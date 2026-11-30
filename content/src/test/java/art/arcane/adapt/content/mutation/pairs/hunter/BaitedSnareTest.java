package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Herbalism, second ability: Baited Snare lures and holds animals that eat the bait. */
class BaitedSnareTest {
  @TempDir
  Path data;

  private HunterBench hunter;
  private Loc spot;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "herbalism", SkillHerbalism.class);
    spot = new Loc(hunter.bench.world, 0.5D, SignatureBench.Y, 0.5D);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void wheatDrawsACowToTheSnare() {
    HunterMob cow = hunter.mob("cow", 6.5D, 0.5D);

    bait(1, "wheat");

    assertThat(cow.pathedTo()).isEqualTo(spot);
  }

  @Test
  void aCowAtTheSnareIsHeld() {
    HunterMob cow = hunter.mob("cow", 1.0D, 0.5D);

    bait(1, "wheat");

    assertThat(cow.modifiers(Attributes.MOVEMENT_SPEED)).isNotEmpty();
  }

  @Test
  void theTopLevelDrawsFromFarther() {
    HunterMob cow = hunter.mob("cow", 14.5D, 0.5D);

    bait(3, "wheat");

    assertThat(cow.pathedTo()).isEqualTo(spot);
  }

  @Test
  void aPigIgnoresWheat() {
    HunterMob pig = hunter.mob("pig", 4.5D, 0.5D);

    bait(3, "wheat");

    assertThat(pig.pathedTo()).isNull();
  }

  private void bait(int level, String item) {
    hunter.learn(AbilitySlot.SECOND, level);
    BaitedSnare snare = hunter.bench.handler("hunter", "herbalism", AbilitySlot.SECOND, BaitedSnare.class);
    snare.bait(hunter.bench.player, spot, BaitedSnare.eaters(Id.minecraft(item)), level);
    hunter.tick(AbilitySlot.SECOND);
  }
}
