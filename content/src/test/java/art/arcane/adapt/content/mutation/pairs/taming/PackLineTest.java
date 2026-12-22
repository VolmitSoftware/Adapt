package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.agility.upgraded.GrapplingLine;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Taming leading Agility, third ability: the Grappling Line throws the pack after you or reels you to a hooked pet. */
class PackLineTest {
  private static final int LANDED = 12;

  @TempDir
  Path data;

  private PetBench pets;
  private Skyrunner skyrunner;
  private GrapplingLine line;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillAgility.class, "agility", AbilitySlot.THIRD);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aGrappleThrowsEveryNearbyPetTowardTheLanding() {
    ready(1);
    PetMob near = pets.wolf(-2D, 0.5D);
    PetMob far = pets.wolf(-12D, 0.5D);
    pets.bench.platform.world().set(0, 62, 10, "stone");

    hook();
    pets.bench.advance(1);

    assertThat(near.velocity().lengthSquared()).as("in radius").isPositive();
    assertThat(far.velocity().lengthSquared()).as("12 blocks is inside 16").isPositive();
  }

  @Test
  void aPetBeyondTheRadiusStaysPut() {
    ready(1);
    PetMob away = pets.wolf(-20D, 0.5D);
    pets.bench.platform.world().set(0, 62, 10, "stone");

    hook();
    pets.bench.advance(1);

    assertThat(away.velocity().lengthSquared()).isZero();
  }

  @Test
  void aHigherLevelReachesFartherPets() {
    ready(3);
    PetMob away = pets.wolf(-22D, 0.5D);
    pets.bench.platform.world().set(0, 62, 10, "stone");

    hook();
    pets.bench.advance(1);

    assertThat(away.velocity().lengthSquared()).as("24 at level 3").isPositive();
  }

  @Test
  void aPackIsCappedAtEightPets() {
    ready(1);
    PetMob[] pack = new PetMob[10];
    for (int i = 0; i < pack.length; i++) {
      pack[i] = pets.wolf(-2D - (i * 0.5D), 0.5D);
    }
    pets.bench.platform.world().set(0, 62, 10, "stone");

    hook();
    pets.bench.advance(1);

    int thrown = 0;
    for (PetMob pet : pack) {
      if (pet.velocity().lengthSquared() > 0D) {
        thrown++;
      }
    }
    assertThat(thrown).isEqualTo(8);
  }

  @Test
  void theLaunchSolvesToLandWithinThreeBlocksOfTheMark() {
    Vec3 from = new Vec3(0.5D, 62D, 0.5D);
    for (double distance : new double[] {6D, 14D, 24D}) {
      Vec3 to = new Vec3(0.5D + (distance * 0.6D), 62D, 0.5D + (distance * 0.8D));
      Vec3 v = PackLine.launchVelocity(from, to, 2.6D);

      Vec3 at = from;
      double vx = v.x();
      double vy = v.y();
      double vz = v.z();
      for (int tick = 0; tick < 100; tick++) {
        at = new Vec3(at.x() + vx, at.y() + vy, at.z() + vz);
        vx *= 0.91D;
        vz *= 0.91D;
        vy = (vy - 0.08D) * 0.98D;
        if (at.y() <= to.y() && vy < 0D) {
          break;
        }
      }

      double miss = Math.hypot(at.x() - to.x(), at.z() - to.z());
      assertThat(miss).as("distance " + distance).isLessThan(3D);
      assertThat(v.length()).isLessThanOrEqualTo(2.6D + 1.0E-6D);
    }
  }

  @Test
  void aLandedPetPouncesOnTheNearestHostileAndItsFirstBiteHitsHarder() {
    ready(1);
    PetMob wolf = pets.wolf(-2D, 0.5D);
    wolf.setAttributeBase(Attributes.ATTACK_DAMAGE, 4D);
    PetMob zombie = pets.enemy("zombie", 2D, 4D);
    pets.bench.platform.world().set(0, 62, 10, "stone");

    hook();
    pets.bench.advance(LANDED);

    assertThat(wolf.target()).isSameAs(zombie);
    assertThat(pets.bite(wolf, zombie, 4D).damage()).as("4 plus 50 percent of 4").isEqualTo(6D, within(1.0E-9D));
    assertThat(pets.bite(wolf, zombie, 4D).damage()).as("only the first bite").isEqualTo(4D, within(1.0E-9D));
  }

  @Test
  void theBonusBiteScalesWithTheLevel() {
    ready(3);
    PetMob wolf = pets.wolf(-2D, 0.5D);
    wolf.setAttributeBase(Attributes.ATTACK_DAMAGE, 4D);
    PetMob zombie = pets.enemy("zombie", 2D, 4D);
    pets.bench.platform.world().set(0, 62, 10, "stone");

    hook();
    pets.bench.advance(LANDED);

    assertThat(pets.bite(wolf, zombie, 4D).damage()).as("4 plus 100 percent of 4").isEqualTo(8D, within(1.0E-9D));
  }

  @Test
  void theBonusDoesNotApplyToAPlayer() {
    ready(1);
    PetMob wolf = pets.wolf(-2D, 0.5D);
    wolf.setAttributeBase(Attributes.ATTACK_DAMAGE, 4D);
    PetMob zombie = pets.enemy("zombie", 2D, 4D);
    pets.bench.platform.world().set(0, 62, 10, "stone");
    hook();
    pets.bench.advance(LANDED);

    PlayerRef rival = pets.bench.platform.player("Rival", 5D, 61D, 5D);

    assertThat(pets.bite(wolf, rival, 4D).damage()).isEqualTo(4D, within(1.0E-9D));
    assertThat(zombie.isDead()).isFalse();
  }

  @Test
  void aProtectedRegionStopsThePounce() {
    ready(1);
    PetMob wolf = pets.wolf(-2D, 0.5D);
    pets.enemy("zombie", 2D, 4D);
    pets.bench.platform.world().set(0, 62, 10, "stone");
    Protector noPve = new NoPve();
    AdaptApi.protection().register(noPve);
    try {
      hook();
      pets.bench.advance(LANDED);
    } finally {
      AdaptApi.protection().unregister(noPve);
    }

    assertThat(wolf.target()).isNull();
  }

  @Test
  void aThrownPetTakesNoFallDamage() {
    ready(1);
    PetMob wolf = pets.wolf(-2D, 0.5D);
    pets.bench.platform.world().set(0, 62, 10, "stone");

    hook();
    pets.bench.advance(1);
    EntityDamageEvent fall = pets.bench.adapt.post(new EntityDamageEvent(wolf, DamageCause.FALL, Id.minecraft("fall"), 6D,
        FinalDamage.IDENTITY));

    assertThat(fall.isCancelled()).isTrue();
  }

  @Test
  void hookingAPetReelsYouToItAndBurstsWithUntouchablesSpeed() {
    ready(1);
    pets.upgrade("agility", Untouchable.class, 1);
    PetMob wolf = pets.wolf(0.5D, 8D);
    Loc arrival = wolf.location().add(0D, wolf.height() * 0.5D, 0D);

    boolean hooked = hooksEntity(wolf);
    reelStarted(arrival);
    pets.player.moveTo(arrival);
    pets.bench.advance(2);

    assertThat(hooked).isTrue();
    assertThat(pets.player.modifiers(Attributes.MOVEMENT_SPEED)).isNotEmpty();
  }

  @Test
  void aPetThatIsNotYoursIsNotHooked() {
    ready(1);
    PetMob stranger = pets.pet("wolf", 0.5D, 8D);
    stranger.setTameOwner(java.util.UUID.randomUUID());

    assertThat(hooksEntity(stranger)).isFalse();
  }

  @Test
  void withoutTheAbilityPetsAreNotHookedOrThrown() {
    pets.mutateOnly();
    skyrunner = pets.upgrade("agility", Skyrunner.class, 1);
    line = (GrapplingLine) skyrunner.getTools().getFirst();
    PetMob wolf = pets.wolf(-2D, 0.5D);
    pets.bench.platform.world().set(0, 62, 10, "stone");

    hook();
    pets.bench.advance(1);

    assertThat(hooksEntity(wolf)).isFalse();
    assertThat(wolf.velocity().lengthSquared()).isZero();
  }

  @Test
  void theCuesCarryTheLaunchWithTheFirstSoundOnlyAndTheLanding() {
    ready(1);
    pets.wolf(-2D, 0.5D);
    pets.wolf(-3D, 0.5D);
    pets.enemy("zombie", 2D, 4D);
    pets.bench.platform.world().set(0, 62, 10, "stone");

    try (TamingCueSpy cues = new TamingCueSpy()) {
      hook();
      pets.bench.advance(LANDED);

      assertThat(cues.named("pack_line").stream().filter((TamingCueSpy.Sent sent) -> "launch".equals(sent.args().text("kind", ""))))
          .hasSize(2).filteredOn((TamingCueSpy.Sent sent) -> sent.args().flag("sound")).hasSize(1);
      assertThat(cues.named("pack_line").stream().filter((TamingCueSpy.Sent sent) -> "land".equals(sent.args().text("kind", ""))))
          .hasSize(2);
    }
  }

  @Test
  void hookingAPetSendsTheAnchorCueAndNoLaunch() {
    ready(1);
    PetMob wolf = pets.wolf(0.5D, 8D);
    Loc mark = wolf.location().add(0D, wolf.height() * 0.5D, 0D);
    PetMob other = pets.wolf(-3D, 0.5D);
    pets.bench.platform.world().set(0, 62, 20, "stone");

    try (TamingCueSpy cues = new TamingCueSpy()) {
      reelStarted(mark);
      pets.bench.advance(1);

      assertThat(cues.named("pack_line").stream().filter((TamingCueSpy.Sent sent) -> "anchor".equals(sent.args().text("kind", ""))))
          .hasSize(1);
      assertThat(cues.named("pack_line").stream().filter((TamingCueSpy.Sent sent) -> "launch".equals(sent.args().text("kind", ""))))
          .isEmpty();
      assertThat(other.velocity().lengthSquared()).isZero();
    }
  }

  /** The call the Grappling Line makes when a reel begins. */
  private void reelStarted(Loc arrival) {
    try {
      java.lang.reflect.Method method = Skyrunner.class.getDeclaredMethod("reelStarted", PlayerRef.class, Loc.class);
      method.setAccessible(true);
      method.invoke(null, pets.player, arrival);
    } catch (ReflectiveOperationException e) {
      throw new AssertionError(e);
    }
  }

  private boolean hooksEntity(PetMob pet) {
    try {
      java.lang.reflect.Method method = Skyrunner.class.getDeclaredMethod("hooksEntity", PlayerRef.class,
          art.arcane.adapt.platform.entity.LivingRef.class);
      method.setAccessible(true);
      return (Boolean) method.invoke(null, pets.player, pet);
    } catch (ReflectiveOperationException e) {
      throw new AssertionError(e);
    }
  }

  private void ready(int level) {
    pets.learn(level);
    skyrunner = pets.upgrade("agility", Skyrunner.class, 1);
    line = (GrapplingLine) skyrunner.getTools().getFirst();
    pets.player.setOnGround(true);
  }

  /** Holds a Grappling Line and right clicks the air with it, aimed at the stone block ahead. */
  private void hook() {
    ItemRef made = line.create(CustomItem.Plain.INSTANCE);
    FakeItem rod = FakeItem.tool("fishing_rod", 64);
    DataKey<CustomItem.Plain> stored = DataKey.of(line.item().id(), line.item().codec());
    rod.data().set(stored, made.data().get(stored));
    pets.player.holding(rod);
    pets.player.setEquipment(EquipmentSlot.MAIN_HAND, rod);
    pets.bench.adapt.post(new PlayerInteractEvent(pets.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        pets.player.inventory().mainHand(), null, BlockFace.UP, null, UseResult.DENY, UseResult.DEFAULT));
  }

  private static final class NoPve implements Protector {
    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return check != ProtectionCheck.PVE;
    }
  }
}
