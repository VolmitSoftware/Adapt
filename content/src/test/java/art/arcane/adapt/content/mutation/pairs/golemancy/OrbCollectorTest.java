package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.value.Loc;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OrbCollectorTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillEnchanting.class;
  }

  @Override
  String partner() {
    return "enchanting";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.THIRD;
  }

  @Test
  void aGathererCollectsOrbsAndHandsThemToYouNearby() {
    learn(1);
    OrbCollector collector = handler(OrbCollector.class);
    rig.golem(GolemBody.COPPER, GolemCoreType.GATHERER, 2.5D, 0.5D);
    GolemOrb orb = bench.world.add(new GolemOrb(new Loc(bench.world, 5.5D, SignatureBench.Y, 0.5D), 7));
    int before = bench.player.totalExperience();

    collector.pulse(bench.player);
    bench.advance(2);

    assertThat(orb.isValid()).isFalse();
    assertThat(bench.player.totalExperience()).isEqualTo(before + 7);
  }

  @Test
  void anOrbThatDoesNotFitIsLeftWhole() {
    learn(1);
    OrbCollector collector = handler(OrbCollector.class);
    rig.golem(GolemBody.COPPER, GolemCoreType.GATHERER, 30.5D, 0.5D);
    GolemOrb first = bench.world.add(new GolemOrb(new Loc(bench.world, 31.5D, SignatureBench.Y, 0.5D), 95));
    collector.pulse(bench.player);
    bench.advance(2);
    assertThat(first.isValid()).isFalse();
    GolemOrb second = bench.world.add(new GolemOrb(new Loc(bench.world, 31.5D, SignatureBench.Y, 0.5D), 50));

    collector.pulse(bench.player);
    bench.advance(2);

    assertThat(second.isValid()).isTrue();
    assertThat(second.experience()).isEqualTo(50);
  }

  @Test
  void whatAGathererHoldsSurvivesAReload() {
    learn(1);
    OrbCollector collector = handler(OrbCollector.class);
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.GATHERER, 30.5D, 0.5D);
    bench.world.add(new GolemOrb(new Loc(bench.world, 31.5D, SignatureBench.Y, 0.5D), 7));
    collector.pulse(bench.player);
    bench.advance(2);
    int before = bench.player.totalExperience();

    collector.unregister();
    golem.mob().moveTo(new Loc(bench.world, 2.5D, SignatureBench.Y, 0.5D));
    collector.pulse(bench.player);
    bench.advance(2);

    assertThat(bench.player.totalExperience()).isEqualTo(before + 7);
  }
}
