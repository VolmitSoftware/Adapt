package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Kinetics, second ability: Springing Mist bounces you in your own clouds. */
class SpringingMistTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillKinetics.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void landingInYourCloudBouncesYouWithNoDamage() {
    bench.ability("brewing", "kinetics", AbilitySlot.SECOND, 1);
    bench.handler("brewing", "kinetics", AbilitySlot.SECOND, SpringingMist.class);
    cloud(bench.player.location());
    bench.player.setFallDistance(8F);

    EntityDamageEvent fall = fall();

    assertThat(fall.isCancelled()).isTrue();
    assertThat(bench.player.velocity().y()).isGreaterThan(0D);
  }

  @Test
  void theTopLevelBouncesHigher() {
    bench.ability("brewing", "kinetics", AbilitySlot.SECOND, 3);
    cloud(bench.player.location());
    bench.player.setFallDistance(8F);

    fall();

    assertThat(bench.player.velocity().y()).isGreaterThan(0.39D);
  }

  @Test
  void landingOutsideTheCloudHurts() {
    bench.ability("brewing", "kinetics", AbilitySlot.SECOND, 3);
    cloud(bench.player.location().add(10D, 0D, 0D));

    assertThat(fall().isCancelled()).isFalse();
  }

  private void cloud(Loc at) {
    ItemRef potion = Potions.vanilla(Potions.Type.LINGERING, Id.minecraft("swiftness"));
    FakeProjectile thrown = new FakeProjectile(potion.type(), at);
    thrown.setShooter(bench.player);
    FakeEntity cloud = bench.world.add(new FakeEntity(Id.minecraft("area_effect_cloud"), at));
    bench.adapt.post(new LingeringPotionSplashEvent(thrown, potion, cloud));
  }

  private EntityDamageEvent fall() {
    return bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.FALL, Id.minecraft("fall"), 6D,
        FinalDamage.IDENTITY));
  }
}
