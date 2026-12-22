package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillTragOul;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Trag'oul, first ability: Leeching Trident heals for part of a thrown hit. */
class LeechingTridentTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillTragOul.class, "tragoul");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aThrownHitHealsFifteenPercentAtTheFirstLevel() {
    sea.ability(AbilitySlot.FIRST, 1, LeechingTrident.class);
    sea.bench.player.setHealth(10D);

    sea.tridentHit(sea.throwTrident(), sea.zombie(3D), 10D);

    assertThat(sea.bench.player.health()).isEqualTo(11.5D);
  }

  @Test
  void rainDoublesTheHealing() {
    sea.ability(AbilitySlot.FIRST, 1, LeechingTrident.class);
    sea.rain();
    sea.bench.player.setHealth(10D);

    sea.tridentHit(sea.throwTrident(), sea.zombie(3D), 10D);

    assertThat(sea.bench.player.health()).isEqualTo(13D);
  }

  @Test
  void withoutTheAbilityNothingHeals() {
    sea.mutateOnly();
    sea.bench.player.setHealth(10D);

    sea.tridentHit(sea.throwTrident(), sea.zombie(3D), 10D);

    assertThat(sea.bench.player.health()).isEqualTo(10D);
  }
}
