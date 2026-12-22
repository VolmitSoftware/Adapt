package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Kinetics, first ability: Bounce Pad turns foundation glass into a bounce. */
class BouncePadTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "kinetics", SkillKinetics.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aMaceBouncesAFreeMonsterAndCrushesOneAgainstStone() {
    rig.learn(AbilitySlot.FIRST, 2, BouncePad.class);
    rig.bench.player.holding(FakeItem.tool("mace", 500));
    FakeLiving free = rig.zombie(0.5D, SignatureBench.Y, 2.5D);
    assertThat(rig.bench.kit.hit(rig.bench.player, free, 5D, false).damage()).isEqualTo(5D);
    rig.bench.advance(2);
    assertThat(free.velocity().y()).isPositive();
    rig.block(0, SignatureBench.Y, 3, "stone");
    assertThat(rig.bench.kit.hit(rig.bench.player, free, 5D, false).damage()).isEqualTo(13D);
  }

  @Test
  void landingOnTintedGlassBouncesAndTakesTheFall() {
    rig.learn(AbilitySlot.FIRST, 1, BouncePad.class);
    rig.block(0, SignatureBench.Y - 1, 0, "tinted_glass");
    rig.bench.player.setFallDistance(10F);

    EntityDamageEvent fall = rig.bench.adapt.post(new EntityDamageEvent(rig.bench.player, DamageCause.FALL, Id.minecraft("fall"), 7D, FinalDamage.IDENTITY));

    assertThat(fall.isCancelled()).isTrue();
  }

  @Test
  void stoneIsNoBounce() {
    rig.learn(AbilitySlot.FIRST, 3, BouncePad.class);
    rig.block(0, SignatureBench.Y - 1, 0, "stone");
    rig.bench.player.setFallDistance(10F);

    EntityDamageEvent fall = rig.bench.adapt.post(new EntityDamageEvent(rig.bench.player, DamageCause.FALL, Id.minecraft("fall"), 7D, FinalDamage.IDENTITY));

    assertThat(fall.isCancelled()).isFalse();
  }
}
