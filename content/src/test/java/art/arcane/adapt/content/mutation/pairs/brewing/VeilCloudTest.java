package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Brewing leading Stealth, first ability: Veil Cloud hides you inside your lingering clouds. */
class VeilCloudTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillStealth.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void standingInYourCloudVeilsYou() {
    bench.ability("brewing", "stealth", AbilitySlot.FIRST, 1);
    bench.handler("brewing", "stealth", AbilitySlot.FIRST, VeilCloud.class);
    FakeEntity cloud = cloud();

    round(cloud);

    assertThat(bench.player.effect(BrewTestKit.INVISIBILITY)).isNotNull();
  }

  @Test
  void aCloudNotThrownWithTheAbilityHidesNothing() {
    bench.kit.mutate("brewing", "stealth");
    FakeEntity cloud = cloud();

    round(cloud);

    assertThat(bench.player.effect(BrewTestKit.INVISIBILITY)).isNull();
  }

  @Test
  void aRoundOfAnUnknownCloudHidesNothing() {
    bench.ability("brewing", "stealth", AbilitySlot.FIRST, 3);
    FakeEntity stray = bench.world.add(new FakeEntity(Id.minecraft("area_effect_cloud"), bench.player.location()));

    round(stray);

    assertThat(bench.player.effect(BrewTestKit.INVISIBILITY)).isNull();
  }

  private FakeEntity cloud() {
    ItemRef potion = Potions.vanilla(Potions.Type.LINGERING, Id.minecraft("swiftness"));
    FakeProjectile thrown = new FakeProjectile(potion.type(), bench.player.location());
    thrown.setShooter(bench.player);
    FakeEntity cloud = bench.world.add(new FakeEntity(Id.minecraft("area_effect_cloud"), bench.player.location()));
    bench.adapt.post(new LingeringPotionSplashEvent(thrown, potion, cloud));
    return cloud;
  }

  private void round(FakeEntity cloud) {
    bench.adapt.post(new AreaEffectCloudApplyEvent(cloud, bench.player, Id.minecraft("swiftness"), List.of(),
        List.of(bench.player)));
  }
}
