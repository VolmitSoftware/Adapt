package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillBrewing;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Brewing, second ability: Cloud Skimmer soaks up a lingering cloud on a slide. */
class CloudSkimmerTest {
  private static final Id SPEED = Id.minecraft("speed");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillBrewing.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void slidingThroughYourCloudKeepsItsEffectLonger() {
    learn(1);
    AgilityParents.slide(bench);
    bench.player.addEffect(EffectInstance.of(SPEED, 100, 0));

    cloud();

    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(220);
  }

  @Test
  void standingInYourCloudIsPlain() {
    learn(3);
    bench.player.addEffect(EffectInstance.of(SPEED, 100, 0));

    cloud();

    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(100);
  }

  private void cloud() {
    FakeEntity cloud = bench.world.add(new FakeEntity(Id.minecraft("area_effect_cloud"), bench.player.location()));
    bench.adapt.post(new AreaEffectCloudApplyEvent(cloud, bench.player, Id.minecraft("swiftness"), List.of(),
        List.<LivingRef>of(bench.player)));
  }

  private void learn(int level) {
    bench.ability("agility", "brewing", AbilitySlot.SECOND, level);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
  }
}
