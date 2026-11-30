package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Hunter leading Axes, third ability: Big Game Sunder adds damage per Sundering Cleave layer on big game. */
class BigGameSunderTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "axes", SkillAxes.class);
    hunter.bench.player.holding(FakeItem.tool("diamond_axe", 1500));
    hunter.mutateOnly();
    hunter.bench.upgrade("hunter", ApexPredator.class, 1);
    hunter.bench.upgrade("axes", SunderingCleave.class, 1);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void oneLayerOnARavagerAddsThreePercent() {
    double plain = secondHit(hunter.mob("ravager", 0.5D, 2.5D, EntityTrait.MONSTER));
    hunter.relearn(AbilitySlot.THIRD, 1);

    assertThat(secondHit(hunter.mob("ravager", 0.5D, 2.5D, EntityTrait.MONSTER))).isCloseTo(plain * 1.03D, within(1.0E-6D));
  }

  @Test
  void theTopLevelAddsFivePercentPerLayer() {
    double plain = secondHit(hunter.mob("ravager", 0.5D, 2.5D, EntityTrait.MONSTER));
    hunter.relearn(AbilitySlot.THIRD, 3);

    assertThat(secondHit(hunter.mob("ravager", 0.5D, 2.5D, EntityTrait.MONSTER))).isCloseTo(plain * 1.05D, within(1.0E-6D));
  }

  @Test
  void aSunderedZombieGetsNothingExtra() {
    double plain = secondHit(hunter.zombie(0.5D, 2.5D));
    hunter.relearn(AbilitySlot.THIRD, 3);

    assertThat(secondHit(hunter.zombie(0.5D, 2.5D))).isCloseTo(plain, within(1.0E-6D));
  }

  private double secondHit(FakeLiving target) {
    hunter.hit(target, 10D);
    return hunter.hit(target, 10D).damage();
  }
}
