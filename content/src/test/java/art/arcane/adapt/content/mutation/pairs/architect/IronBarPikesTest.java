package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Swords, third ability: Iron Bar Pikes cut hostiles touching your bars. */
class IronBarPikesTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "swords", SkillSwords.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aHostileAgainstYourBarsIsCut() {
    IronBarPikes pikes = rig.learn(AbilitySlot.THIRD, 1, IronBarPikes.class);
    rig.place(4, SignatureBench.Y, 4, "iron_bars");
    FakeLiving zombie = rig.zombie(5.1D, SignatureBench.Y, 4.5D);

    pikes.onTick();
    rig.bench.advance(2);

    assertThat(zombie.damageTaken()).isGreaterThanOrEqualTo(2D);
  }

  @Test
  void barsYouDidNotPlaceDoNotCut() {
    IronBarPikes pikes = rig.learn(AbilitySlot.THIRD, 3, IronBarPikes.class);
    rig.block(4, SignatureBench.Y, 4, "iron_bars");
    FakeLiving zombie = rig.zombie(5.1D, SignatureBench.Y, 4.5D);

    pikes.onTick();
    rig.bench.advance(2);

    assertThat(zombie.damageTaken()).isZero();
  }
}
