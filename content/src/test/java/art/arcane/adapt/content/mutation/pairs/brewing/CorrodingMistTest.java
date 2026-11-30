package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Axes, third ability: Corroding Mist stacks Sunder on enemies in your clouds. */
class CorrodingMistTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillAxes.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  private FakeLiving armored(double x) {
    FakeLiving zombie = MutationKit.zombie(bench.world, x, SignatureBench.Y, 0.5D);
    zombie.setAttributeBase(Attributes.ARMOR, 10D);
    return zombie;
  }

  @Test
  void anEnemyInYourCloudLosesArmor() {
    bench.ability("brewing", "axes", AbilitySlot.THIRD, 1);
    bench.handler("brewing", "axes", AbilitySlot.THIRD, CorrodingMist.class);
    FakeLiving zombie = armored(1.5D);

    round(zombie);

    assertThat(zombie.attributeValue(Attributes.ARMOR)).isLessThan(10D);
  }

  @Test
  void aSecondRoundTooSoonAddsNoStack() {
    bench.ability("brewing", "axes", AbilitySlot.THIRD, 1);
    FakeLiving zombie = armored(1.5D);
    round(zombie);
    double after = zombie.attributeValue(Attributes.ARMOR);

    round(zombie);

    assertThat(zombie.attributeValue(Attributes.ARMOR)).isEqualTo(after);
  }

  @Test
  void aCloudSomeoneElseThrewCorrodesNothing() {
    bench.ability("brewing", "axes", AbilitySlot.THIRD, 3);
    FakeLiving zombie = armored(1.5D);
    FakeEntity cloud = bench.world.add(new FakeEntity(Id.minecraft("area_effect_cloud"), zombie.location()));

    bench.adapt.post(new AreaEffectCloudApplyEvent(cloud, zombie, Id.minecraft("poison"), List.of(), List.of(zombie)));

    assertThat(zombie.attributeValue(Attributes.ARMOR)).isEqualTo(10D);
  }

  private void round(FakeLiving zombie) {
    FakeEntity cloud = bench.world.add(new FakeEntity(Id.minecraft("area_effect_cloud"), zombie.location()));
    bench.adapt.post(new AreaEffectCloudApplyEvent(cloud, bench.player, Id.minecraft("poison"), List.of(), List.of(zombie)));
  }
}
