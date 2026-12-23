package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Taming leading Axes, first ability: mounted axe swings cleave both of the mount's flanks. */
class OutriderTest {
  private static final double SWING = 10D;

  @TempDir
  Path data;

  private PetBench pets;
  private FakeItem axe;
  private SunderingCleave cleave;
  private PetMob horse;
  private PetMob front;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillAxes.class, "axes", AbilitySlot.FIRST);
    axe = FakeItem.tool("iron_axe", 250);
    pets.player.holding(axe);
    horse = pets.pet("horse", 0.5D, 0.5D);
    horse.trait(EntityTrait.HORSE);
    front = pets.enemy("zombie", 0.5D, 2.5D);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  private Outrider learn(int level) {
    pets.learn(level);
    cleave = pets.upgrade("axes", SunderingCleave.class, 1);
    return pets.handler(Outrider.class);
  }

  private void ride() {
    horse.addPassenger(pets.player);
  }

  private EntityDamageByEntityEvent swing() {
    EntityDamageByEntityEvent hit = pets.bench.kit.hit(pets.player, front, SWING, false);
    pets.bench.advance(2);
    return hit;
  }

  private List<AdaptEffectEvent> cues() {
    List<AdaptEffectEvent> seen = new ArrayList<>();
    pets.bench.adapt.bus().register(new Object(), AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (TamingDeclarations.CUE_OUTRIDER.equals(event.cue())) {
        seen.add(event);
      }
    });
    return seen;
  }

  @Test
  void aMountedSwingCleavesBothFlanksAndNotTheForwardCone() {
    learn(1);
    ride();
    PetMob left = pets.enemy("zombie", 3.5D, 0.5D);
    PetMob right = pets.enemy("zombie", -2.5D, 0.5D);
    PetMob cone = pets.enemy("zombie", 1.5D, 3.5D);
    List<AdaptEffectEvent> cues = cues();

    double dealt = swing().damage();

    assertThat(left.damageTaken()).isCloseTo(dealt * 0.7D, within(1.0E-9D));
    assertThat(right.damageTaken()).isCloseTo(dealt * 0.7D, within(1.0E-9D));
    assertThat(cone.damageTaken()).as("Sundering Cleave's cone is suppressed").isZero();
    assertThat(cleave.stacks(pets.player, left)).isPositive();
    assertThat(cues).hasSize(1);
  }

  @Test
  void onPaperAMountedSwingCleavesTheFlanksToo() {
    learn(1);
    ride();
    PetMob left = pets.enemy("zombie", 3.5D, 0.5D);

    double dealt = BridgedPost.post(pets.bench.adapt.bus(), () -> new EntityDamageByEntityEvent(front, pets.player,
        pets.player, DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), SWING, false, FinalDamage.IDENTITY)).damage();
    pets.bench.advance(2);

    assertThat(left.damageTaken()).isCloseTo(dealt * 0.7D, within(1.0E-9D));
  }

  @Test
  void onFootTheSwingStaysSunderingCleavesCone() {
    learn(3);
    PetMob left = pets.enemy("zombie", 3.5D, 0.5D);
    PetMob cone = pets.enemy("zombie", 1.5D, 3.5D);

    swing();

    assertThat(left.damageTaken()).isZero();
    assertThat(cone.damageTaken()).isPositive();
  }

  @Test
  void aMountSomeoneElseOwnsDoesNotCount() {
    learn(3);
    horse.setTameOwner(UUID.randomUUID());
    ride();
    PetMob left = pets.enemy("zombie", 3.5D, 0.5D);

    swing();

    assertThat(left.damageTaken()).isZero();
  }

  @Test
  void theLevelRaisesTheShareAndTheReach() {
    learn(3);
    ride();
    PetMob near = pets.enemy("zombie", 3.5D, 0.5D);
    PetMob far = pets.enemy("zombie", 6.0D, 0.5D);

    double dealt = swing().damage();

    assertThat(near.damageTaken()).isCloseTo(dealt, within(1.0E-9D));
    assertThat(far.damageTaken()).as("6 blocks out is inside level 3's reach").isPositive();
  }

  @Test
  void beyondTheFlankLengthNothingIsHit() {
    learn(1);
    ride();
    PetMob far = pets.enemy("zombie", 5.5D, 0.5D);

    swing();

    assertThat(far.damageTaken()).isZero();
  }

  @Test
  void speedAddsDamageAndCapsByLevel() {
    Outrider outrider = learn(1);
    horse.setVelocity(new Vec3(0D, 0D, 0.4D));
    ride();
    PetMob left = pets.enemy("zombie", 3.5D, 0.5D);

    EntityDamageByEntityEvent capped = swing();
    pets.bench.kit.learn("taming", "axes", AbilitySlot.FIRST, 3);
    double uncapped = swing().damage();

    assertThat(uncapped / capped.damage()).as("8 bps gives 48 percent, capped at 40 at level 1")
        .isCloseTo(1.48D / 1.4D, within(1.0E-9D));
    assertThat(left.damageTaken()).isCloseTo((capped.damage() * 0.7D) + uncapped, within(1.0E-9D));
    assertThat(outrider.speedBonus(6D, 1)).isCloseTo(0.24D, within(1.0E-9D));
    assertThat(outrider.speedBonus(3D, 1)).isZero();
    assertThat(outrider.speedBonus(20D, 3)).isCloseTo(0.8D, within(1.0E-9D));
  }

  @Test
  void theGroundTheHorseCoversCountsAsItsSpeed() {
    Outrider outrider = learn(1);
    ride();
    for (int tick = 0; tick < 5; tick++) {
      outrider.onTick();
      pets.bench.advance(1);
      horse.moveTo(horse.location().add(0D, 0D, 0.4D));
    }
    outrider.onTick();
    pets.bench.advance(1);

    assertThat(outrider.speed(pets.player, horse)).isGreaterThan(5D);
  }

  @Test
  void aGallopThrowsFlankHitsOffThePath() {
    learn(1);
    ride();
    horse.setVelocity(new Vec3(0D, 0D, 0.4D));
    PetMob left = pets.enemy("zombie", 3.5D, 0.5D);

    swing();

    assertThat(left.velocity().x()).as("pushed away from the mount").isPositive();
  }

  @Test
  void eachFlankStrikesAtMostEight() {
    learn(1);
    ride();
    List<PetMob> line = new ArrayList<>();
    for (int i = 0; i < 10; i++) {
      line.add(pets.enemy("zombie", 1.5D + (i * 0.25D), -0.5D + ((i % 3) * 0.5D)));
    }

    swing();

    assertThat(line.stream().filter((PetMob mob) -> mob.damageTaken() > 0D).count()).isEqualTo(8L);
  }

  @Test
  void aPlayerOnTheFlankTakesHalf() {
    learn(1);
    ride();
    FakePlayer rival = pets.bench.platform.player("Rival", 3.5D, SignatureBench.Y, 0.5D);

    double dealt = swing().damage();

    assertThat(rival.damageTaken()).isCloseTo(dealt * 0.7D * 0.5D, within(1.0E-9D));
  }

  @Test
  void theMountAndAnyPetAreNeverHit() {
    learn(3);
    ride();
    PetMob wolf = pets.wolf(-2.5D, 0.5D);
    PetMob stranger = pets.animal("wolf", 3.5D, 0.5D);
    stranger.trait(EntityTrait.TAMEABLE);
    stranger.setTameOwner(UUID.randomUUID());

    swing();

    assertThat(wolf.damageTaken()).isZero();
    assertThat(stranger.damageTaken()).isZero();
    assertThat(horse.damageTaken()).isZero();
  }

  @Test
  void aSwingThatHitsAFlankCostsOneDurability() {
    learn(1);
    ride();
    pets.enemy("zombie", 3.5D, 0.5D);
    pets.enemy("zombie", -2.5D, 0.5D);

    swing();

    assertThat(pets.player.inventory().mainHand().damage()).isEqualTo(1);
  }

  @Test
  void aSwingWithEmptyFlanksCostsNothing() {
    learn(1);
    ride();

    swing();

    assertThat(pets.player.inventory().mainHand().damage()).isZero();
  }
}
