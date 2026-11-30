package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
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

/** Brewing leading Agility, second ability: Updraft Cloud turns a Leaping cloud into a launch pad. */
class UpdraftCloudTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillAgility.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void aJumpInYourLeapingCloudLaunchesHigherThanAPlainJump() {
    bench.ability("brewing", "agility", AbilitySlot.SECOND, 1);
    bench.handler("brewing", "agility", AbilitySlot.SECOND, UpdraftCloud.class);
    pad("leaping");

    bench.adapt.post(new PlayerJumpEvent(bench.player, bench.player.location()));

    assertThat(bench.player.velocity().y()).isGreaterThan(0.42D);
  }

  @Test
  void landingInThePadTakesNoFallDamage() {
    bench.ability("brewing", "agility", AbilitySlot.SECOND, 3);
    pad("leaping");

    EntityDamageEvent fall = bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.FALL, Id.minecraft("fall"), 8D,
        FinalDamage.IDENTITY));

    assertThat(fall.isCancelled()).isTrue();
  }

  @Test
  void anotherLingeringBrewIsNoPad() {
    bench.ability("brewing", "agility", AbilitySlot.SECOND, 3);
    pad("poison");

    EntityDamageEvent fall = bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.FALL, Id.minecraft("fall"), 8D,
        FinalDamage.IDENTITY));

    assertThat(fall.isCancelled()).isFalse();
  }

  private void pad(String potion) {
    ItemRef item = BrewTestKit.brewed(bench.player, Potions.Type.LINGERING, potion);
    FakeProjectile thrown = new FakeProjectile(item.type(), bench.player.location());
    thrown.setShooter(bench.player);
    FakeEntity cloud = bench.world.add(new FakeEntity(Id.minecraft("area_effect_cloud"), bench.player.location()));
    bench.adapt.post(new LingeringPotionSplashEvent(thrown, item, cloud));
  }
}
