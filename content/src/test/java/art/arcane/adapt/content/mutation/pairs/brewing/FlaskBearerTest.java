package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.content.adaptation.brewing.BrewingDoses;
import art.arcane.adapt.content.golem.GolemCargo;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeMob;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;

/** Brewing leading Golemancy, second ability: Flask Bearer lets a golem throw the potions you load into it. */
class FlaskBearerTest {
  private static final double Z = 0.5D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private BrewGolems golems;
  private MockedStatic<GolemCargo> cargo;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillGolemancy.class));
    BrewTestKit.registries(bench.platform);
    golems = new BrewGolems(bench);
    cargo = mockStatic(GolemCargo.class);
    cargo.when(() -> GolemCargo.deposit(any(), any())).thenReturn(Optional.empty());
  }

  @AfterEach
  void stop() {
    cargo.close();
    golems.close();
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  private FlaskBearer ability(int level) {
    bench.ability("brewing", "golemancy", AbilitySlot.SECOND, level);
    FlaskBearer flask = bench.handler("brewing", "golemancy", AbilitySlot.SECOND, FlaskBearer.class);
    flask.getConfig().healSpacingMillisByLevel = new long[]{0L, 0L, 0L};
    flask.getConfig().throwSpacingMillisByLevel = new long[]{0L, 0L, 0L};
    return flask;
  }

  private void load(GolemHandle golem, ItemRef potion) {
    bench.player.inventory().setMainHand(potion);
    bench.adapt.post(new PlayerInteractEntityEvent(bench.player, golem.entity(), Hand.MAIN_HAND, new Vec3(0D, 0D, 0D)));
  }

  private ItemRef splash(String potion) {
    return BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, potion);
  }

  private FakeLiving hurtPet(double x, UUID owner) {
    FakeLiving wolf = BrewTestKit.pet(bench, x);
    wolf.setTameOwner(owner);
    wolf.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    wolf.setHealth(5D);
    return wolf;
  }

  private FakeLiving zombie(double x) {
    FakeLiving zombie = MutationKit.zombie(bench.world, x, SignatureBench.Y, Z);
    zombie.trait(EntityTrait.ENEMY);
    return zombie;
  }

  @Test
  void rightClickingYourGolemWithYourPotionMovesItIntoTheGolem() {
    FlaskBearer flask = ability(1);
    GolemHandle golem = golems.golem(2.5D);

    load(golem, splash("healing"));

    assertThat(bench.player.inventory().mainHand().isEmpty()).isTrue();
    FakeLiving pet = hurtPet(3.5D, bench.player.uuid());
    flask.tick(bench.player);
    bench.advance(2);
    assertThat(pet.health()).isGreaterThan(5D);
  }

  @Test
  void aGolemYouBuiltTakesThePotionToo() {
    ability(1);
    GolemHandle golem = golems.golem(2.5D);
    MobOrigin.record(golem.entity(), CreatureSpawnEvent.Reason.BUILD_IRONGOLEM);

    load(golem, splash("healing"));

    assertThat(bench.player.inventory().mainHand().isEmpty()).isTrue();
  }

  @Test
  void aPotionYouDidNotBrewStaysInYourHand() {
    ability(3);
    GolemHandle golem = golems.golem(2.5D);

    load(golem, BrewTestKit.brewed(bench.platform.player("Rival", 9D, SignatureBench.Y, Z), Potions.Type.SPLASH, "healing"));

    assertThat(bench.player.inventory().mainHand().isEmpty()).isFalse();
  }

  @Test
  void theGolemHoldsOnlyOnePotionAtTheFirstLevel() {
    ability(1);
    GolemHandle golem = golems.golem(2.5D);

    load(golem, splash("healing"));
    load(golem, splash("regeneration"));

    assertThat(bench.player.inventory().mainHand().isEmpty()).isFalse();
  }

  @Test
  void theGolemHoldsThreePotionsAtTheTopLevel() {
    ability(3);
    GolemHandle golem = golems.golem(2.5D);

    for (String potion : List.of("healing", "regeneration", "poison")) {
      load(golem, splash(potion));
      assertThat(bench.player.inventory().mainHand().isEmpty()).isTrue();
    }
    load(golem, splash("slowness"));

    assertThat(bench.player.inventory().mainHand().isEmpty()).isFalse();
  }

  @Test
  void aHelpfulDoseGoesToAnAllyUnderHalfHealthAndNotToOneAbove() {
    FlaskBearer flask = ability(1);
    GolemHandle golem = golems.golem(2.5D);
    load(golem, splash("healing"));
    FakeLiving healthy = BrewTestKit.pet(bench, 3.5D);
    healthy.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    healthy.setHealth(18D);

    flask.tick(bench.player);
    bench.advance(2);
    assertThat(healthy.health()).isCloseTo(18D, within(1.0E-9D));

    FakeLiving hurt = hurtPet(4.5D, bench.player.uuid());
    flask.tick(bench.player);
    bench.advance(2);

    assertThat(hurt.health()).isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void theOwnerUnderHalfHealthIsHealedToo() {
    FlaskBearer flask = ability(1);
    GolemHandle golem = golems.golem(2.5D);
    load(golem, splash("healing"));
    bench.player.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    bench.player.setHealth(6D);

    flask.tick(bench.player);
    bench.advance(2);

    assertThat(bench.player.health()).isCloseTo(7D, within(1.0E-9D));
  }

  @Test
  void aHarmfulDoseSplashesTheGolemsTargetAndWhatStandsNearIt() {
    FlaskBearer flask = ability(1);
    GolemHandle golem = golems.golem(2.5D);
    load(golem, splash("poison"));
    FakeLiving target = zombie(6.5D);
    FakeLiving beside = zombie(7.5D);
    FakeLiving far = zombie(12.5D);
    golems.body(golem).setTarget(target);

    flask.tick(bench.player);
    bench.advance(2);

    assertThat(target.hasEffect(BrewTestKit.POISON)).isTrue();
    assertThat(beside.hasEffect(BrewTestKit.POISON)).isTrue();
    assertThat(far.hasEffect(BrewTestKit.POISON)).isFalse();
  }

  @Test
  void aHarmfulPotionIsNotThrownWhenTheGolemHasNoTarget() {
    FlaskBearer flask = ability(1);
    GolemHandle golem = golems.golem(2.5D);
    load(golem, splash("poison"));
    FakeLiving bystander = zombie(6.5D);

    flask.tick(bench.player);
    bench.advance(2);

    assertThat(bystander.hasEffect(BrewTestKit.POISON)).isFalse();
  }

  @Test
  void fourDosesThenTheEmptyBottleGoesToTheGolemsStorage() {
    FlaskBearer flask = ability(1);
    GolemHandle golem = golems.golem(2.5D);
    load(golem, splash("poison"));
    FakeLiving target = zombie(6.5D);
    golems.body(golem).setTarget(target);

    for (int dose = 0; dose < 3; dose++) {
      flask.tick(bench.player);
      bench.advance(2);
    }
    cargo.verify(() -> GolemCargo.deposit(any(), any()), never());

    flask.tick(bench.player);
    bench.advance(2);
    ArgumentCaptor<ItemRef> bottle = ArgumentCaptor.forClass(ItemRef.class);
    cargo.verify(() -> GolemCargo.deposit(eq(golem), bottle.capture()), times(1));
    assertThat(bottle.getValue().type()).isEqualTo(Id.minecraft("glass_bottle"));

    flask.tick(bench.player);
    bench.advance(2);
    cargo.verify(() -> GolemCargo.deposit(any(), any()), times(1));
  }

  @Test
  void aGolemThatDiesDropsTheOpenedBottleOnceAndRestoresNothingElse() {
    FlaskBearer flask = ability(1);
    GolemHandle golem = golems.golem(2.5D);
    load(golem, splash("poison"));
    FakeLiving target = zombie(6.5D);
    golems.body(golem).setTarget(target);
    flask.tick(bench.player);
    bench.advance(2);

    flask.released(golem);
    flask.released(golem);

    ArgumentCaptor<ItemRef> dropped = ArgumentCaptor.forClass(ItemRef.class);
    cargo.verify(() -> GolemCargo.dropWithCargo(eq(golem), dropped.capture()), times(1));
    assertThat(BrewingDoses.opened(dropped.getValue())).isTrue();
  }

  @Test
  void aGolemNeverThrowsAtAnotherPlayersPetOrHealsIt() {
    FlaskBearer flask = ability(1);
    GolemHandle golem = golems.golem(2.5D);
    UUID stranger = UUID.randomUUID();
    load(golem, splash("poison"));
    FakeLiving theirs = BrewTestKit.pet(bench, 6.5D);
    theirs.setTameOwner(stranger);
    golems.body(golem).setTarget(theirs);

    flask.tick(bench.player);
    bench.advance(2);

    assertThat(theirs.hasEffect(BrewTestKit.POISON)).isFalse();

    GolemHandle second = golems.golem(3.5D);
    load(second, splash("healing"));
    FakeLiving hurtTheirs = hurtPet(4.5D, stranger);
    flask.tick(bench.player);
    bench.advance(2);

    assertThat(hurtTheirs.health()).isCloseTo(5D, within(1.0E-9D));
  }

  @Test
  void aLoadedGolemShowsItsOwnCue() {
    FlaskBearer flask = ability(1);
    GolemHandle golem = golems.golem(2.5D);
    List<AdaptEffectEvent> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.FLASK_BEARER);

    load(golem, splash("healing"));
    flask.tick(bench.player);
    bench.advance(2);

    assertThat(cues).hasSizeGreaterThanOrEqualTo(2);
  }

  /** The cue of one healing potion thrown at {@code pet} by a golem two blocks from it. */
  private AdaptEffectEvent thrownAt(FakeLiving pet) {
    FlaskBearer flask = ability(1);
    load(golems.golem(pet.location().x() - 2D), splash("healing"));
    List<AdaptEffectEvent> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.FLASK_BEARER);
    flask.tick(bench.player);
    bench.advance(2);
    return cues.stream().filter((AdaptEffectEvent cue) -> "throw".equals(cue.args().text("kind", ""))).findFirst().orElseThrow();
  }

  @Test
  void theThrowCarriesTheWayToItsTargetWhereNoItemFlies() {
    FakeLiving pet = hurtPet(4.5D, bench.player.uuid());

    AdaptEffectEvent thrown = thrownAt(pet);

    Vec3 middle = pet.location().position().add(0D, pet.height() * 0.5D, 0D);
    Vec3 flight = thrown.args().vector("flight", null);
    assertThat(flight).isNotNull();
    assertThat(flight.x()).isCloseTo(2D, within(1.0E-6D));
    assertThat(thrown.location().position().add(flight).distance(middle)).isLessThan(1.0E-6D);
  }

  @Test
  void theThrowCarriesNoWayWhereTheItemItselfFlies() {
    AdaptPorts.install(FlyInPort.class, new FlyInPort() {
      @Override
      public boolean available() {
        return true;
      }
    });
    try {
      assertThat(thrownAt(hurtPet(4.5D, bench.player.uuid())).args().vector("flight", null)).isNull();
    } finally {
      AdaptPorts.uninstall(FlyInPort.class);
    }
  }
}
