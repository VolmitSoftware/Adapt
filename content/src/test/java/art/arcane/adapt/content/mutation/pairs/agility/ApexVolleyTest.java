package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.brewing.BrewHookKit;
import art.arcane.adapt.content.adaptation.brewing.upgraded.AlchemistsBandolier;
import art.arcane.adapt.content.adaptation.brewing.upgraded.MasterDistiller;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Agility leading Brewing, third ability: Apex Volley throws bandolier potions at the top of a high jump. */
class ApexVolleyTest {
  private static final Id POISON = BrewHookKit.POISON;
  private static final Id SLOWNESS = BrewHookKit.SLOWNESS;
  private static final Id WITHER = BrewHookKit.WITHER;
  private static final Id REGENERATION = BrewHookKit.REGENERATION;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillBrewing.class));
    BrewHookKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aHighJumpThrowsOneBottleAtLevelOneAtTheNearestHostile() {
    learn(1);
    bandolier(splash(POISON), splash(SLOWNESS));
    FakeLiving near = BrewHookKit.zombie(bench, 3.5D);
    FakeLiving far = BrewHookKit.zombie(bench, 7.5D);

    volley();

    List<ProjectileRef> thrown = thrown();
    assertThat(thrown).hasSize(1);
    assertThat(thrown.getFirst().location().distance(near.location().add(0D, 2.5D, 0D))).isLessThan(0.5D);
    assertThat(thrown.getFirst().location().distance(far.location().add(0D, 2.5D, 0D))).isGreaterThan(1D);
  }

  @Test
  void theLevelScalesTheVolleyAndEachBottleFindsADifferentTarget() {
    learn(3);
    bandolier(splash(POISON), splash(SLOWNESS), splash(WITHER));
    List<FakeLiving> crowd = List.of(BrewHookKit.zombie(bench, 3.5D), BrewHookKit.zombie(bench, 5.5D), BrewHookKit.zombie(bench, 7.5D));

    volley();

    List<ProjectileRef> thrown = thrown();
    assertThat(thrown).hasSize(3);
    for (FakeLiving zombie : crowd) {
      assertThat(thrown.stream().filter((ProjectileRef p) -> p.location().distance(zombie.location().add(0D, 2.5D, 0D)) < 0.5D)).hasSize(1);
    }
  }

  @Test
  void aBeneficialBottleGoesToYourPetAndAHarmfulOneToTheHostile() {
    learn(2);
    bandolier(splash(POISON), splash(REGENERATION));
    FakeLiving zombie = BrewHookKit.zombie(bench, 4.5D);
    FakeLiving wolf = BrewHookKit.pet(bench, 6.5D);

    volley();

    List<ProjectileRef> thrown = thrown();
    assertThat(thrown).hasSize(2);
    assertThat(thrown.stream().filter((ProjectileRef p) -> p.location().distance(zombie.location().add(0D, 2.5D, 0D)) < 0.5D)).hasSize(1);
    assertThat(thrown.stream().filter((ProjectileRef p) -> p.location().distance(wolf.location().add(0D, 2.5D, 0D)) < 0.5D)).hasSize(1);
  }

  @Test
  void aBeneficialBottleLandsAtYourFeetWhenNoPetIsNear() {
    learn(1);
    bandolier(splash(REGENERATION));

    volley();

    List<ProjectileRef> thrown = thrown();
    assertThat(thrown).hasSize(1);
    assertThat(thrown.getFirst().location().distance(bench.player.location())).isLessThan(2D);
  }

  @Test
  void thrownBottlesAreTakenOutOfTheBandolier() {
    learn(2);
    bandolier(splash(POISON), splash(SLOWNESS), splash(WITHER));
    BrewHookKit.zombie(bench, 3.5D);
    BrewHookKit.zombie(bench, 5.5D);

    volley();

    assertThat(AlchemistsBandolier.slots(bench.player, (ItemRef potion) -> true, 9)).hasSize(1);
  }

  @Test
  void anEmptyBandolierThrowsNothing() {
    learn(3);
    bandolier();
    BrewHookKit.zombie(bench, 3.5D);

    volley();

    assertThat(thrown()).isEmpty();
  }

  @Test
  void anotherPlayersPetIsNeverTargeted() {
    learn(1);
    bandolier(splash(REGENERATION));
    FakeLiving stranger = BrewHookKit.pet(bench, 4.5D);
    stranger.setTameOwner(java.util.UUID.randomUUID());

    volley();

    List<ProjectileRef> thrown = thrown();
    assertThat(thrown).hasSize(1);
    assertThat(thrown.getFirst().location().distance(stranger.location().add(0D, 2.5D, 0D))).isGreaterThan(1D);
  }

  @Test
  void aHostileBehindAWallIsNotTargeted() {
    learn(1);
    bandolier(splash(POISON));
    BrewHookKit.zombie(bench, 4.5D).setLineOfSight(false);
    bench.player.setLineOfSight(false);

    volley();

    assertThat(thrown()).isEmpty();
  }

  @Test
  void aSecondVolleyWaitsForTheCooldown() {
    learn(1);
    bandolier(splash(POISON), splash(SLOWNESS));
    BrewHookKit.zombie(bench, 3.5D);
    BrewHookKit.zombie(bench, 5.5D);

    volley();
    bench.player.setOnGround(true);
    volley();

    assertThat(thrown()).hasSize(1);
  }

  private ItemRef splash(Id effect) {
    return BrewHookKit.brewed(bench.player, Potions.Type.SPLASH, EffectInstance.of(effect, 600, 0));
  }

  private void bandolier(ItemRef... potions) {
    MasterDistiller distiller = bench.upgrade("brewing", MasterDistiller.class, 1);
    AlchemistsBandolier bandolier = (AlchemistsBandolier) distiller.getTools().getFirst();
    AlchemistsBandolier.Data loaded = new AlchemistsBandolier.Data();
    try {
      Field field = AlchemistsBandolier.Data.class.getDeclaredField("potions");
      field.setAccessible(true);
      field.set(loaded, Base64.getEncoder().encodeToString(AdaptApi.platform().host().items().serializeItems(List.of(potions))));
    } catch (ReflectiveOperationException error) {
      throw new AssertionError(error);
    }
    bench.player.inventory().setItem(5, bandolier.create(loaded));
  }

  /** A charged jump off the ground, then the first move that does not climb. */
  private void volley() {
    bench.player.setOnGround(true);
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerJumpEvent(bench.player, bench.player.location()));
    bench.player.setOnGround(false);
    Loc from = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, from, from.add(0D, -0.1D, 0D)));
    bench.advance(1);
  }

  private List<ProjectileRef> thrown() {
    List<ProjectileRef> found = new ArrayList<>();
    for (EntityRef entity : bench.world.entities()) {
      if (entity instanceof ProjectileRef projectile && projectile.type().path().equals("splash_potion")) {
        found.add(projectile);
      }
    }
    return found;
  }

  private void learn(int level) {
    bench.ability("agility", "brewing", AbilitySlot.THIRD, level);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
  }
}
