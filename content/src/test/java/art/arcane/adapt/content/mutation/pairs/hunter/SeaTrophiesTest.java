package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.entity.EntityTrait;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Seaborne, third ability: Sea Trophies rolls sea loot from clean kills in water. */
class SeaTrophiesTest {
  @TempDir
  Path data;

  private HunterBench hunter;
  private SeaTrophies trophies;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "seaborne", SkillSeaborne.class);
    hunter.mutateOnly();
    hunter.bench.upgrade("hunter", StalkersTrail.class, 1);
    hunter.relearn(AbilitySlot.THIRD, 1);
    trophies = hunter.bench.handler("hunter", "seaborne", AbilitySlot.THIRD, SeaTrophies.class);
    trophies.getConfig().commonChance = 1D;
    hunter.bench.player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aCleanKillInWaterDropsPrismarineOrInk() {
    kill("cod", true);

    assertThat(hunter.count("prismarine_shard") + hunter.count("ink_sac")).isEqualTo(1);
  }

  @Test
  void aSureRareRollGivesADrownedsTrident() {
    hunter.relearn(AbilitySlot.THIRD, 3);
    trophies.getConfig().rareChanceByLevel = new double[]{1D, 1D, 1D};

    kill("drowned", true);

    assertThat(hunter.count("trident")).isEqualTo(1);
  }

  @Test
  void aKillOnLandDropsNoSeaTrophy() {
    kill("cod", false);

    assertThat(hunter.count("prismarine_shard") + hunter.count("ink_sac")).isZero();
  }

  private void kill(String type, boolean inWater) {
    HunterMob mob = hunter.mob(type, 0.5D, 2.5D, EntityTrait.MONSTER);
    mob.setInWater(inWater);
    hunter.kill(mob);
  }
}
