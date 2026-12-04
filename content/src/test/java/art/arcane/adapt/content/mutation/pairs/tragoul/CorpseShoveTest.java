package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.PlagueNova;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Kinetics, second ability: Corpse Shove throws nova victims away from the corpse. */
class CorpseShoveTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillKinetics.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aNovaHitThrowsTheVictimAwayFromTheCorpse() {
    bench.ability("tragoul", "kinetics", AbilitySlot.SECOND, 1);
    bench.upgrade("tragoul", PlagueNova.class, 1);
    assertThat(bench.handler("tragoul", "kinetics", AbilitySlot.SECOND, CorpseShove.class)).isNotNull();
    FakeLiving corpse = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);
    FakeLiving victim = MutationKit.zombie(bench.world, 6.5D, SignatureBench.Y, 0.5D);
    NovaTestKit.kill(bench, corpse);

    NovaTestKit.novaHit(bench, victim, 4D);
    bench.advance(2);

    Vec3 push = victim.velocity();
    assertThat(push.x()).isCloseTo(0.6D, within(1.0E-9D));
    assertThat(push.z()).isCloseTo(0D, within(1.0E-9D));
    assertThat(push.y()).isPositive();
  }

  @Test
  void theTopLevelThrowsTwiceAsFar() {
    bench.ability("tragoul", "kinetics", AbilitySlot.SECOND, 3);
    bench.upgrade("tragoul", PlagueNova.class, 1);
    FakeLiving corpse = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 4.5D);
    FakeLiving victim = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
    NovaTestKit.kill(bench, corpse);

    NovaTestKit.novaHit(bench, victim, 4D);
    bench.advance(2);

    assertThat(victim.velocity().z()).isCloseTo(-1.2D, within(1.0E-9D));
  }

  @Test
  void anOrdinaryHitThrowsNothing() {
    bench.ability("tragoul", "kinetics", AbilitySlot.SECOND, 3);
    bench.upgrade("tragoul", PlagueNova.class, 1);
    FakeLiving corpse = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);
    FakeLiving victim = MutationKit.zombie(bench.world, 6.5D, SignatureBench.Y, 0.5D);
    NovaTestKit.kill(bench, corpse);

    bench.kit.hit(bench.player, victim, 4D, false);
    bench.advance(2);

    assertThat(victim.velocity().x()).isZero();
  }
}
