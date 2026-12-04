package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.PlagueNova;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Axes, first ability: Splintered Bones sunders nova victims and drops their shields. */
class SplinteredBonesTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillAxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aNovaHitGivesOneSunderStackAtTheFirstLevel() {
    bench.ability("tragoul", "axes", AbilitySlot.FIRST, 1);
    bench.upgrade("tragoul", PlagueNova.class, 1);
    assertThat(bench.handler("tragoul", "axes", AbilitySlot.FIRST, SplinteredBones.class)).isNotNull();
    FakeLiving victim = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);
    victim.setAttributeBase(Attributes.ARMOR, 10D);

    NovaTestKit.novaHit(bench, victim, 4D);

    assertThat(victim.attributeValue(Attributes.ARMOR)).isCloseTo(8D, within(1.0E-9D));
  }

  @Test
  void theTopLevelGivesThreeStacksAndDropsAShield() {
    bench.ability("tragoul", "axes", AbilitySlot.FIRST, 3);
    bench.upgrade("tragoul", PlagueNova.class, 1);
    FakeLiving victim = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);
    victim.setAttributeBase(Attributes.ARMOR, 10D);
    FakePlayer blocker = bench.platform.player("Blocker", 3.5D, SignatureBench.Y, 3.5D);
    blocker.setBlocking(true);

    NovaTestKit.novaHit(bench, victim, 4D);
    NovaTestKit.novaHit(bench, blocker, 4D);
    bench.advance(1);

    assertThat(victim.attributeValue(Attributes.ARMOR)).isCloseTo(4D, within(1.0E-9D));
    assertThat(blocker.cooldownTicks(Id.minecraft("shield"))).isPositive();
  }

  @Test
  void anOrdinaryHitSundersNothing() {
    bench.ability("tragoul", "axes", AbilitySlot.FIRST, 3);
    bench.upgrade("tragoul", PlagueNova.class, 1);
    FakeLiving victim = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);
    victim.setAttributeBase(Attributes.ARMOR, 10D);

    bench.kit.hit(bench.player, victim, 4D, false);

    assertThat(victim.attributeValue(Attributes.ARMOR)).isCloseTo(10D, within(1.0E-9D));
  }
}
