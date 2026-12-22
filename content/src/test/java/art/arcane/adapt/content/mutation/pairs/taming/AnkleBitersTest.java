package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Taming leading Agility, second ability: a slide trips what it passes and the pack leaps in. */
class AnkleBitersTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final int AFTER_THE_SLIDE = 60;

  @TempDir
  Path data;

  private PetBench pets;
  private Slipstream stream;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillAgility.class, "agility", AbilitySlot.SECOND);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aSlideTripsTheHostilesItPassesWithSlownessAndALift() {
    ready(1);
    pets.wolf(-2.5D, 0.5D);
    PetMob zombie = pets.enemy("zombie", 0.5D, 1.5D);

    slide();

    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(2);
    assertThat(zombie.effect(SLOWNESS).durationTicks()).isEqualTo(20);
    assertThat(zombie.velocity().y()).isEqualTo(0.35D, within(1.0E-9D));
  }

  @Test
  void aHigherLevelTripsLongerAndMoreAtOnce() {
    ready(3);
    pets.wolf(-2.5D, 0.5D);
    PetMob[] line = new PetMob[9];
    for (int i = 0; i < line.length; i++) {
      line[i] = pets.enemy("zombie", 0.5D, 1.5D + (i * 0.1D));
    }

    slide();

    int tripped = 0;
    for (PetMob zombie : line) {
      if (zombie.hasEffect(SLOWNESS)) {
        tripped++;
        assertThat(zombie.effect(SLOWNESS).durationTicks()).isEqualTo(40);
      }
    }
    assertThat(tripped).as("level 3 trips up to 8").isEqualTo(8);
  }

  @Test
  void levelOneTripsAtMostFour() {
    ready(1);
    pets.wolf(-2.5D, 0.5D);
    PetMob[] line = new PetMob[6];
    for (int i = 0; i < line.length; i++) {
      line[i] = pets.enemy("zombie", 0.5D, 1.5D + (i * 0.1D));
    }

    slide();

    int tripped = 0;
    for (PetMob zombie : line) {
      tripped += zombie.hasEffect(SLOWNESS) ? 1 : 0;
    }
    assertThat(tripped).isEqualTo(4);
  }

  @Test
  void noPetNearbyMeansNoTrip() {
    ready(1);
    PetMob zombie = pets.enemy("zombie", 0.5D, 1.5D);

    slide();

    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void aCreatureOutOfReachIsLeftAlone() {
    ready(1);
    pets.wolf(-2.5D, 0.5D);
    PetMob zombie = pets.enemy("zombie", 9.5D, 9.5D);

    slide();

    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void aPetNeverTripsAndAnotherPlayersPetIsLeftAlone() {
    ready(1);
    PetMob own = pets.wolf(0.5D, 1.5D);
    PlayerRef stranger = pets.bench.platform.player("Stranger", 5.5D, 61D, 5.5D);
    PetMob theirs = PetMob.animal(pets.bench.platform, Id.minecraft("wolf"), 0.5D, 1.8D);
    theirs.setTameOwner(stranger.uuid());

    slide();

    assertThat(own.hasEffect(SLOWNESS)).isFalse();
    assertThat(theirs.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void aPassiveAnimalIsNotTripped() {
    ready(1);
    pets.wolf(-2.5D, 0.5D);
    PetMob cow = pets.animal("cow", 0.5D, 1.5D);

    slide();

    assertThat(cow.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void aTrippedPlayerOnlyStumblesAndIsNotLifted() {
    ready(1);
    pets.wolf(-2.5D, 0.5D);
    FakePlayer rival = pets.bench.platform.player("Rival", 0.5D, 61D, 1.5D);

    slide();

    assertThat(rival.effect(SLOWNESS).amplifier()).isEqualTo(1);
    assertThat(rival.effect(SLOWNESS).durationTicks()).isEqualTo(10);
    assertThat(rival.velocity().y()).isZero();
  }

  @Test
  void aProtectedRegionBlocksTheTrip() {
    ready(1);
    pets.wolf(-2.5D, 0.5D);
    PetMob zombie = pets.enemy("zombie", 0.5D, 1.5D);
    Protector noPve = new NoPve();
    AdaptApi.protection().register(noPve);
    try {
      slide();
    } finally {
      AdaptApi.protection().unregister(noPve);
    }

    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void theSameCreatureIsNotTrippedAgainWithinFourSeconds() {
    ready(1);
    pets.wolf(-2.5D, 0.5D);
    PetMob zombie = pets.enemy("zombie", 0.5D, 1.5D);
    try (TamingCueSpy cues = new TamingCueSpy()) {
      slide();
      zombie.removeEffect(SLOWNESS);
      pets.bench.advance(AFTER_THE_SLIDE);
      pets.player.setSneaking(false);
      pets.bench.adapt.post(new PlayerToggleSneakEvent(pets.player, false));
      pets.bench.advance(10);
      stream.resetSlide(pets.player.uuid());
      slide();

      assertThat(cues.named("ankle_biters").stream().filter((TamingCueSpy.Sent sent) -> "kick".equals(sent.args().text("kind", ""))))
          .as("a second slide happened").hasSize(2);
      assertThat(cues.named("ankle_biters").stream().filter((TamingCueSpy.Sent sent) -> "trip".equals(sent.args().text("kind", ""))))
          .as("but only the first tripped").hasSize(1);
    }
  }

  @Test
  void everyPetLeapsAtTheTrippedCreatureAndItsNextBiteHitsHarder() {
    ready(1);
    PetMob wolf = pets.wolf(-3.5D, 0.5D);
    wolf.setAttributeBase(Attributes.ATTACK_DAMAGE, 4D);
    PetMob zombie = pets.enemy("zombie", 0.5D, 1.5D);

    slide();
    pets.bench.advance(AFTER_THE_SLIDE);

    assertThat(wolf.target()).isSameAs(zombie);
    assertThat(wolf.velocity().lengthSquared()).isPositive();
    assertThat(pets.bite(wolf, zombie, 4D).damage()).as("4 plus 60 percent of 4").isEqualTo(6.4D, within(1.0E-9D));
    assertThat(pets.bite(wolf, zombie, 4D).damage()).as("only the next bite").isEqualTo(4D, within(1.0E-9D));
  }

  @Test
  void theMarkedBiteExpiresWhenItsWindowCloses() {
    ready(1);
    pets.handler(AnkleBiters.class).getConfig().biteWindowMillis = 1L;
    PetMob wolf = pets.wolf(-3.5D, 0.5D);
    wolf.setAttributeBase(Attributes.ATTACK_DAMAGE, 4D);
    PetMob zombie = pets.enemy("zombie", 0.5D, 1.5D);
    slide();
    pets.bench.advance(AFTER_THE_SLIDE);
    // PetBites keeps its windows on the wall clock, so a 1 ms window is waited out on it.
    long closed = System.currentTimeMillis() + 5L;
    while (System.currentTimeMillis() < closed) {
      Thread.onSpinWait();
    }

    assertThat(pets.bite(wolf, zombie, 4D).damage()).isEqualTo(4D, within(1.0E-9D));
  }

  @Test
  void theTripSendsItsCuesWithTheGroundAndTheFirstSoundOnly() {
    ready(1);
    pets.wolf(-2.5D, 0.5D);
    pets.enemy("zombie", 0.5D, 1.5D);
    pets.enemy("zombie", 0.5D, 1.9D);
    try (TamingCueSpy cues = new TamingCueSpy()) {
      slide();
      pets.bench.advance(AFTER_THE_SLIDE);

      assertThat(cues.named("ankle_biters").stream().filter((TamingCueSpy.Sent sent) -> "kick".equals(sent.args().text("kind", ""))))
          .hasSize(1);
      assertThat(cues.named("ankle_biters").stream().filter((TamingCueSpy.Sent sent) -> "trip".equals(sent.args().text("kind", ""))))
          .hasSize(2).filteredOn((TamingCueSpy.Sent sent) -> sent.args().flag("sound")).hasSize(1);
      assertThat(cues.named("ankle_biters").stream().filter((TamingCueSpy.Sent sent) -> "pounce".equals(sent.args().text("kind", ""))))
          .isNotEmpty().allSatisfy((TamingCueSpy.Sent sent) -> assertThat(sent.args().has("direction")).isTrue());
    }
  }

  private void ready(int level) {
    pets.learn(level);
    stream = pets.upgrade("agility", Slipstream.class, 1);
  }

  /** A sprint, then a sneak: the Slipstream slide. */
  private void slide() {
    pets.player.setSprinting(true);
    pets.player.setOnGround(true);
    Loc at = pets.player.location();
    pets.bench.adapt.post(new PlayerMoveEvent(pets.player, at, at));
    pets.player.setSneaking(true);
    pets.bench.adapt.post(new PlayerToggleSneakEvent(pets.player, true));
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
