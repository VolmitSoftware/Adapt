package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.FallGuard;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.value.Rgb;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Kinetics, second ability: Springing Mist bounces you when you land in a mist your brew left. */
class SpringingMistTest {
  private static final double GROUND = SignatureBench.Y;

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

  private ItemRef weakness() {
    return BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "weakness");
  }

  private PotionSplashEvent splash(FakePlayer thrower, ItemRef potion, Loc at, LivingRef... hit) {
    FakeProjectile thrown = new FakeProjectile(potion.type(), at);
    thrown.setShooter(thrower);
    thrown.setItem(potion);
    Map<LivingRef, Double> affected = new LinkedHashMap<>();
    for (LivingRef living : hit) {
      affected.put(living, 1D);
    }
    return bench.adapt.post(new PotionSplashEvent(thrown, potion, Brews.effects(potion), affected));
  }

  /** {@code who} rises {@code drop} blocks above the ground at {@code x, z}, then lands there with no fall distance. */
  private void dropOnto(FakePlayer who, double x, double z, double drop) {
    Loc ground = new Loc(bench.world, x, GROUND, z);
    Loc peak = ground.add(0D, drop, 0D);
    who.moveTo(ground);
    who.setOnGround(false);
    bench.adapt.post(new PlayerMoveEvent(who, ground, peak));
    who.moveTo(peak);
    who.setFallDistance(0F);
    who.setOnGround(true);
    bench.adapt.post(new PlayerMoveEvent(who, peak, ground));
    who.moveTo(ground);
  }

  /** A fall hit, also handed to a FallGuard watch directly so the guard the mist armed is read either way. */
  private EntityDamageEvent fall(FakePlayer who) {
    EntityDamageEvent hurt = bench.adapt.post(new EntityDamageEvent(who, DamageCause.FALL, Id.minecraft("fall"), 6D, FinalDamage.IDENTITY));
    new FallGuard.Watch().on(hurt);
    return hurt;
  }

  @Test
  void aSmashLandingAfterAFiveBlockDropInYourSplashMistBouncesYouWithNoLingeringCloud() {
    bench.ability("brewing", "kinetics", AbilitySlot.SECOND, 1);
    bench.handler("brewing", "kinetics", AbilitySlot.SECOND, SpringingMist.class);
    splash(bench.player, weakness(), new Loc(bench.world, 5.5D, GROUND, 0.5D));

    dropOnto(bench.player, 6.5D, 0.5D, 5D);

    assertThat(bench.player.velocity().y()).isGreaterThan(0D);
  }

  @Test
  void landingBesideACreatureYourSplashReachedFiveBlocksFromTheImpactBounces() {
    bench.ability("brewing", "kinetics", AbilitySlot.SECOND, 1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 10.5D, GROUND, 0.5D);
    splash(bench.player, weakness(), new Loc(bench.world, 4.5D, GROUND, 0.5D), zombie);

    dropOnto(bench.player, 11.5D, 0.5D, 5D);

    assertThat(bench.player.velocity().y()).isGreaterThan(0D);
  }

  @Test
  void aTwoBlockDropDoesNotBounce() {
    bench.ability("brewing", "kinetics", AbilitySlot.SECOND, 3);
    splash(bench.player, weakness(), new Loc(bench.world, 5.5D, GROUND, 0.5D));

    dropOnto(bench.player, 5.5D, 0.5D, 2D);

    assertThat(bench.player.velocity().y()).isZero();
  }

  @Test
  void aSplashWaterBottleLeavesNoMist() {
    bench.ability("brewing", "kinetics", AbilitySlot.SECOND, 3);
    splash(bench.player, Potions.vanilla(Potions.Type.SPLASH, Id.minecraft("water")), new Loc(bench.world, 5.5D, GROUND, 0.5D));

    dropOnto(bench.player, 5.5D, 0.5D, 5D);

    assertThat(bench.player.velocity().y()).isZero();
  }

  @Test
  void anotherPlayersBrewLeavesNoMist() {
    bench.ability("brewing", "kinetics", AbilitySlot.SECOND, 3);
    ItemRef theirs = Potions.vanilla(Potions.Type.SPLASH, Id.minecraft("weakness"));
    Brews.stamp(theirs, UUID.randomUUID());
    splash(bench.player, theirs, new Loc(bench.world, 5.5D, GROUND, 0.5D));

    dropOnto(bench.player, 5.5D, 0.5D, 5D);

    assertThat(bench.player.velocity().y()).isZero();
  }

  @Test
  void fallDamageInsideTheMistIsCancelledAndFiresNoSecondBounce() {
    bench.ability("brewing", "kinetics", AbilitySlot.SECOND, 3);
    splash(bench.player, weakness(), new Loc(bench.world, 5.5D, GROUND, 0.5D));
    dropOnto(bench.player, 5.5D, 0.5D, 5D);
    bench.player.setVelocity(Vec3.ZERO);
    bench.player.setFallDistance(5F);

    EntityDamageEvent hurt = fall(bench.player);

    assertThat(hurt.isCancelled()).isTrue();
    assertThat(bench.player.velocity().y()).isZero();
  }

  @Test
  void fallDamageOutsideTheMistHurts() {
    bench.ability("brewing", "kinetics", AbilitySlot.SECOND, 3);
    splash(bench.player, weakness(), new Loc(bench.world, 20.5D, GROUND, 0.5D));
    bench.player.moveTo(new Loc(bench.world, 0.5D, GROUND, 0.5D));

    assertThat(fall(bench.player).isCancelled()).isFalse();
  }

  @Test
  void aSplashMistIsGoneAfterTwentySixSecondsAtTheTopLevel() {
    bench.ability("brewing", "kinetics", AbilitySlot.SECOND, 3);
    splash(bench.player, weakness(), new Loc(bench.world, 5.5D, GROUND, 0.5D));
    bench.advance(521);

    dropOnto(bench.player, 5.5D, 0.5D, 5D);

    assertThat(bench.player.velocity().y()).isZero();
  }

  @Test
  void aTeammateBouncesAndAStrangerDoesNot() {
    bench.ability("brewing", "kinetics", AbilitySlot.SECOND, 3);
    FakePlayer mate = bench.platform.player("Mate", 5.5D, GROUND, 1.5D);
    FakePlayer stranger = bench.platform.player("Stranger", 5.5D, GROUND, -0.5D);
    bench.adapt.join(mate);
    bench.adapt.join(stranger);
    bench.player.addTeammate(mate);
    splash(bench.player, weakness(), new Loc(bench.world, 5.5D, GROUND, 0.5D));

    dropOnto(mate, 5.5D, 1.5D, 5D);
    dropOnto(stranger, 5.5D, -0.5D, 5D);

    assertThat(mate.velocity().y()).isGreaterThan(0D);
    assertThat(stranger.velocity().y()).isZero();
  }

  @Test
  void aLingeringLeapingBrewIsNoMistButAnotherLingeringBrewIs() {
    bench.ability("brewing", "kinetics", AbilitySlot.SECOND, 3);
    cloud(BrewTestKit.brewed(bench.player, Potions.Type.LINGERING, "leaping"), new Loc(bench.world, 5.5D, GROUND, 0.5D));

    dropOnto(bench.player, 5.5D, 0.5D, 5D);
    assertThat(bench.player.velocity().y()).isZero();

    cloud(BrewTestKit.brewed(bench.player, Potions.Type.LINGERING, "swiftness"), new Loc(bench.world, 15.5D, GROUND, 0.5D));
    dropOnto(bench.player, 15.5D, 0.5D, 5D);

    assertThat(bench.player.velocity().y()).isGreaterThan(0D);
  }

  @Test
  void theBounceLiftStaysBelowTheDropsImpactSpeedAtTheTopLevel() {
    bench.ability("brewing", "kinetics", AbilitySlot.SECOND, 3);
    splash(bench.player, weakness(), new Loc(bench.world, 5.5D, GROUND, 0.5D));

    dropOnto(bench.player, 5.5D, 0.5D, 8D);

    assertThat(bench.player.velocity().y()).isGreaterThan(0D).isLessThan(Math.sqrt(2D * 0.08D * 8D));
  }

  private void cloud(ItemRef potion, Loc at) {
    FakeProjectile thrown = new FakeProjectile(potion.type(), at);
    thrown.setShooter(bench.player);
    FakeEntity cloud = bench.world.add(new FakeEntity(Id.minecraft("area_effect_cloud"), at));
    bench.adapt.post(new LingeringPotionSplashEvent(thrown, potion, cloud));
  }

  @Test
  void eachOfTheFirstSixReachedCreaturesCarriesADripInTheBrewColour() {
    bench.ability("brewing", "kinetics", AbilitySlot.SECOND, 1);
    List<AdaptEffectEvent> drips = BrewTestKit.cues(bench, BrewingDeclarations.Cues.MIST_DRIP);
    FakeLiving[] reached = new FakeLiving[8];
    for (int index = 0; index < reached.length; index++) {
      reached[index] = MutationKit.zombie(bench.world, 5.5D + index * 0.3D, GROUND, 1.5D);
    }

    splash(bench.player, weakness(), new Loc(bench.world, 5.5D, GROUND, 0.5D), reached);

    assertThat(drips).hasSize(SpringingMist.DRIPPING);
    assertThat(drips.getFirst().entity()).isSameAs(reached[0]);
    assertThat(drips.getFirst().args().number("radius", 0D)).isEqualTo(2D);
    assertThat(drips.getFirst().args().color("color", null)).isEqualTo(Rgb.of(0x484D48));
    assertThat(drips.getFirst().args().integer("ticks", 0)).isPositive();
  }
}
