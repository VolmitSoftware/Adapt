package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Blocking, second ability: Planted Cloud keeps a cloud at your feet full size in Bastion Stance. */
class PlantedCloudTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillBlocking.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  private EntityDamageByEntityEvent blockedHit(FakeLiving attacker) {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY, (double base) -> base));
  }

  @Test
  void holdingTheStanceKeepsDosingAMobAtTheCloudsFullRadius() {
    bench.ability("brewing", "blocking", AbilitySlot.SECOND, 1);
    bench.handler("brewing", "blocking", AbilitySlot.SECOND, PlantedCloud.class);
    FakeEntity cloud = plant();
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.0D, 61D, 0.5D);
    stance(true);

    bench.advance(21);

    assertThat(zombie.effect(BrewTestKit.POISON)).isEqualTo(EffectInstance.of(BrewTestKit.POISON, 225, 0));
    assertThat(cloud.isValid()).isTrue();
  }

  @Test
  void theHoldOutlastsTheCloudVanillaShrankAway() {
    bench.ability("brewing", "blocking", AbilitySlot.SECOND, 3);
    FakeEntity cloud = plant();
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.0D, 61D, 0.5D);
    stance(true);
    bench.advance(21);
    cloud.remove();
    zombie.removeEffect(BrewTestKit.POISON);

    bench.advance(21);

    assertThat(zombie.effect(BrewTestKit.POISON)).isNotNull();
  }

  @Test
  void droppingTheStanceStopsTheHold() {
    bench.ability("brewing", "blocking", AbilitySlot.SECOND, 3);
    plant();
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.0D, 61D, 0.5D);
    stance(false);

    bench.advance(41);

    assertThat(zombie.effect(BrewTestKit.POISON)).isNull();
  }

  @Test
  void aCloudFarFromYouIsNotPlanted() {
    bench.ability("brewing", "blocking", AbilitySlot.SECOND, 3);
    ItemRef potion = BrewTestKit.brewed(bench.player, Potions.Type.LINGERING, "poison");
    FakeProjectile thrown = new FakeProjectile(potion.type(), bench.player.location());
    thrown.setShooter(bench.player);
    FakeEntity cloud = bench.world.add(new FakeEntity(Id.minecraft("area_effect_cloud"), bench.player.location().add(10D, 0D, 0D)));
    bench.adapt.post(new LingeringPotionSplashEvent(thrown, potion, cloud));
    FakeLiving zombie = MutationKit.zombie(bench.world, 10.5D, 61D, 0.5D);
    stance(true);

    bench.advance(41);

    assertThat(zombie.effect(BrewTestKit.POISON)).isNull();
  }

  @Test
  void theHeldCloudLeavesAPlayerWhereFightingIsOffUnharmed() {
    bench.ability("brewing", "blocking", AbilitySlot.SECOND, 1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.0D, 61D, 0.5D);
    FakePlayer bystander = bench.platform.player("Bystander", 2.0D, 61D, 1.5D);

    BrewTestKit.withoutPvp(() -> {
      plant();
      stance(true);
      bench.advance(21);
    });

    assertThat(bystander.effect(BrewTestKit.POISON)).isNull();
    assertThat(zombie.effect(BrewTestKit.POISON)).isNotNull();
  }

  private FakeEntity plant() {
    ItemRef potion = BrewTestKit.brewed(bench.player, Potions.Type.LINGERING, "poison");
    FakeProjectile thrown = new FakeProjectile(potion.type(), bench.player.location());
    thrown.setShooter(bench.player);
    FakeEntity cloud = bench.world.add(new FakeEntity(Id.minecraft("area_effect_cloud"), bench.player.location()));
    bench.adapt.post(new LingeringPotionSplashEvent(thrown, potion, cloud));
    return cloud;
  }

  private void stance(boolean held) {
    bench.player.inventory().setOffHand(FakeItem.of("shield"));
    bench.player.setBlocking(held);
    bench.player.setSneaking(held);
  }
}
