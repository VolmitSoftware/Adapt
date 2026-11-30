package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Tragoul, first ability: Thorned Masonry hurts hostiles touching your blocks. */
class ThornedMasonryTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "tragoul", SkillTragOul.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aHostileTouchingYourNewBlockIsHurtAndYouHeal() {
    ThornedMasonry thorns = rig.learn(AbilitySlot.FIRST, 1, ThornedMasonry.class);
    rig.place(4, SignatureBench.Y, 4, "stone");
    FakeLiving zombie = rig.zombie(5.2D, SignatureBench.Y, 4.5D);
    rig.bench.player.setHealth(10D);

    thorns.onTick();
    rig.bench.advance(2);

    assertThat(zombie.damageTaken()).isPositive();
    assertThat(rig.bench.player.health()).isGreaterThan(10D);
  }

  @Test
  void blocksSomeoneElsePlacedHaveNoThorns() {
    ThornedMasonry thorns = rig.learn(AbilitySlot.FIRST, 3, ThornedMasonry.class);
    rig.block(4, SignatureBench.Y, 4, "stone");
    FakeLiving zombie = rig.zombie(5.2D, SignatureBench.Y, 4.5D);

    thorns.onTick();
    rig.bench.advance(2);

    assertThat(zombie.damageTaken()).isZero();
  }
}
