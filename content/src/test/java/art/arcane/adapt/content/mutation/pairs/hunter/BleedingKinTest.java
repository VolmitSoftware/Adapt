package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.adaptation.tragoul.TragoulGlobe;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EntityTrait;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Hunter leading Trag'Oul, first ability: Bleeding Kin spreads hits on a trailed mob to its kind. */
class BleedingKinTest {
  @TempDir
  Path data;

  private HunterBench hunter;
  private StalkersTrail trail;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "tragoul", SkillTragOul.class);
    hunter.mutateOnly();
    trail = hunter.bench.upgrade("hunter", StalkersTrail.class, 1);
    ((AdaptationConfig) hunter.bench.registry.getAdaptation(TragoulGlobe.ID).getConfig()).enabled = false;
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void theNearestZombieTakesFourTenthsOfTheHit() {
    hunter.relearn(AbilitySlot.FIRST, 1);
    HunterMob kin = hunter.zombie(4.5D, 2.5D);

    strikeTrailed(true);

    assertThat(kin.damageTaken()).isCloseTo(4D, within(1.0E-6D));
  }

  @Test
  void theTopLevelSendsSeventyPercent() {
    hunter.relearn(AbilitySlot.FIRST, 3);
    HunterMob kin = hunter.zombie(4.5D, 2.5D);

    strikeTrailed(true);

    assertThat(kin.damageTaken()).isCloseTo(7D, within(1.0E-6D));
  }

  @Test
  void anotherKindIsSpared() {
    hunter.relearn(AbilitySlot.FIRST, 3);
    HunterMob skeleton = hunter.mob("skeleton", 4.5D, 2.5D, EntityTrait.MONSTER);

    strikeTrailed(true);

    assertThat(skeleton.damageTaken()).isZero();
  }

  private void strikeTrailed(boolean trailed) {
    HunterMob prey = hunter.zombie(0.5D, 2.5D);
    if (trailed) {
      trail.wounds.mark(hunter.bench.player, prey, 2_000L, 32D, 64);
    }
    hunter.hit(prey, 10D);
    hunter.bench.advance(1);
  }
}
