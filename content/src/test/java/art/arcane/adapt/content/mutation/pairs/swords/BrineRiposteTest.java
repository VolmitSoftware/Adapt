package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.value.Id;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Seaborne, third ability: Brine Riposte heals a wet riposte. */
class BrineRiposteTest {
  @TempDir
  Path data;

  private RiposteBench swords;

  @BeforeEach
  void start() {
    swords = new RiposteBench(data, SkillSeaborne.class, "seaborne", AbilitySlot.THIRD);
    swords.bench.player.setHealth(10D);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void theCurrentHoldsAMobEvenOnDryGround() {
    swords.ability(3);
    swords.armByBlock();
    swords.hit(swords.zombie, 4D);
    assertThat(swords.zombie.effect(Id.minecraft("slowness")).durationTicks()).isEqualTo(80);
  }

  @Test
  void aWetRiposteHeals() {
    swords.ability(1);
    assertThat(swords.handler(BrineRiposte.class)).isNotNull();
    swords.armByBlock();
    swords.bench.player.setHealth(10D);
    swords.bench.player.setInWater(true);

    swords.hit(swords.zombie, 4D);

    assertThat(swords.bench.player.health()).isEqualTo(11D);
  }

  @Test
  void theTopLevelHealsMore() {
    swords.ability(3);
    swords.armByBlock();
    swords.bench.player.setHealth(10D);
    swords.bench.player.setInWater(true);

    swords.hit(swords.zombie, 4D);

    assertThat(swords.bench.player.health()).isEqualTo(13D);
  }

  @Test
  void aDryRiposteHealsNothing() {
    swords.ability(3);
    swords.armByBlock();
    swords.bench.player.setHealth(10D);

    swords.hit(swords.zombie, 4D);

    assertThat(swords.bench.player.health()).isEqualTo(10D);
  }
}
