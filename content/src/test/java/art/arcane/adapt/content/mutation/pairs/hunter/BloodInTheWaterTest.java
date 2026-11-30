package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Seaborne, first ability: Blood in the Water sends dolphins after trailed prey in water. */
class BloodInTheWaterTest {
  @TempDir
  Path data;

  private HunterBench hunter;
  private StalkersTrail trail;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "seaborne", SkillSeaborne.class);
    hunter.mutateOnly();
    trail = hunter.bench.upgrade("hunter", StalkersTrail.class, 1);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aTrailedMobInWaterDrawsADolphinAndIsSlowed() {
    hunter.relearn(AbilitySlot.FIRST, 1);
    HunterMob dolphin = hunter.mob("dolphin", 6.5D, 2.5D);

    HunterMob prey = wounded(true, true);

    assertThat(dolphin.target()).isEqualTo(prey);
    assertThat(prey.hasEffect(Id.minecraft("slowness"))).isTrue();
  }

  @Test
  void theTopLevelSendsFourHunters() {
    hunter.relearn(AbilitySlot.FIRST, 3);
    HunterMob[] pod = {hunter.mob("dolphin", 6.5D, 2.5D), hunter.mob("axolotl", 7.5D, 2.5D),
        hunter.mob("dolphin", 8.5D, 2.5D), hunter.mob("axolotl", 9.5D, 2.5D)};

    HunterMob prey = wounded(true, true);

    for (HunterMob hunterMob : pod) {
      assertThat(hunterMob.target()).isEqualTo(prey);
    }
  }

  @Test
  void aTrailedMobOnLandIsLeftAlone() {
    hunter.relearn(AbilitySlot.FIRST, 3);
    HunterMob dolphin = hunter.mob("dolphin", 6.5D, 2.5D);

    wounded(true, false);

    assertThat(dolphin.target()).isNull();
  }

  private HunterMob wounded(boolean trailed, boolean inWater) {
    HunterMob prey = hunter.zombie(0.5D, 2.5D);
    prey.setInWater(inWater);
    if (trailed) {
      trail.wounds.mark(hunter.bench.player, prey, 2_000L, 32D, 64);
    }
    hunter.hit(prey, 2D);
    hunter.bench.advance(3);
    return prey;
  }
}
