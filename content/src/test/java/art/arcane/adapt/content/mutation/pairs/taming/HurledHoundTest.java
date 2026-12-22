package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.axe.AxeSmash;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Taming leading Axes, third ability: a sneaking Worldsplitter throw hurls a pet that lands with a smash. */
class HurledHoundTest {
  private static final int LANDED = 4;

  @TempDir
  Path data;

  private PetBench pets;
  private SunderingCleave cleave;
  private Worldsplitter worldsplitter;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillAxes.class, "axes", AbilitySlot.THIRD);
    pets.player.holding(FakeItem.tool("iron_axe", 250));
    pets.player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  private HurledHound learn(int level) {
    pets.learn(level);
    worldsplitter = pets.upgrade("axes", Worldsplitter.class, 1);
    cleave = pets.upgrade("axes", SunderingCleave.class, 1);
    return pets.handler(HurledHound.class);
  }

  /** Left-clicks the air; the axe Worldsplitter threw, or null. */
  private ProjectileRef gesture() {
    pets.bench.adapt.post(new PlayerInteractEvent(pets.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        FakeItem.empty(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    for (EntityRef entity : pets.bench.world.entities()) {
      if (entity instanceof ProjectileRef ball && ball.isValid() && pets.player.uuid().equals(ball.shooterId())) {
        return ball;
      }
    }
    return null;
  }

  private PetMob wolf() {
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    wolf.setAttributeBase(Attributes.ATTACK_DAMAGE, 4D);
    return wolf;
  }

  @Test
  void aSneakingThrowHurlsThePetAndKeepsTheAxeInHand() {
    learn(1);
    PetMob wolf = wolf();

    ProjectileRef axe = gesture();
    pets.bench.advance(1);

    assertThat(axe).as("the axe is not thrown").isNull();
    assertThat(wolf.velocity().z()).as("flies along the aim").isPositive();
    assertThat(pets.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("iron_axe"));
  }

  @Test
  void standingUpTheAxeIsThrownAndThePetStays() {
    learn(1);
    PetMob wolf = wolf();
    pets.player.setSneaking(false);

    ProjectileRef axe = gesture();
    pets.bench.advance(1);

    assertThat(axe).isNotNull();
    assertThat(wolf.velocity().lengthSquared()).isZero();
  }

  @Test
  void aPetBeyondThreeBlocksIsNotThrown() {
    learn(1);
    PetMob far = pets.wolf(4.5D, 0.5D);

    ProjectileRef axe = gesture();
    pets.bench.advance(1);

    assertThat(axe).isNotNull();
    assertThat(far.velocity().lengthSquared()).isZero();
  }

  @Test
  void mountsAndLlamasAreNeverThrown() {
    learn(3);
    PetMob horse = pets.pet("horse", 1.5D, 0.5D);
    horse.trait(EntityTrait.HORSE);
    PetMob llama = pets.pet("llama", 0.5D, 1.5D);

    ProjectileRef axe = gesture();
    pets.bench.advance(1);

    assertThat(axe).isNotNull();
    assertThat(horse.velocity().lengthSquared()).isZero();
    assertThat(llama.velocity().lengthSquared()).isZero();
  }

  @Test
  void aCatIsThrownToo() {
    learn(1);
    PetMob cat = pets.pet("cat", 1.5D, 0.5D);

    assertThat(gesture()).isNull();
    pets.bench.advance(1);

    assertThat(cat.velocity().lengthSquared()).isPositive();
  }

  @Test
  void theLandingSmashesAtTheLevelsShareAndSparesThePet() {
    learn(1);
    PetMob wolf = wolf();
    PetMob zombie = pets.enemy("zombie", 1.5D, 2.5D);

    gesture();
    pets.bench.advance(LANDED);

    double full = worldsplitter.getSmashDamage(1) * 0.7D;
    assertThat(zombie.damageTaken()).isCloseTo(AxeSmash.falloffValue(full, full * 0.4D, 2D,
        worldsplitter.getSmashRadius(1)), within(1.0E-6D));
    assertThat(wolf.damageTaken()).isZero();
    assertThat(pets.player.damageTaken()).isZero();
  }

  @Test
  void aHigherLevelSmashesHarder() {
    learn(3);
    wolf();
    PetMob zombie = pets.enemy("zombie", 1.5D, 2.5D);

    gesture();
    pets.bench.advance(LANDED);

    double full = worldsplitter.getSmashDamage(1);
    assertThat(zombie.damageTaken()).isCloseTo(AxeSmash.falloffValue(full, full * 0.4D, 2D,
        worldsplitter.getSmashRadius(1)), within(1.0E-6D));
  }

  @Test
  void theFirstBiteHitsTwiceAsHardAndShredsOnce() {
    learn(1);
    PetMob wolf = wolf();
    PetMob zombie = pets.enemy("zombie", 1.5D, 2.5D);

    gesture();
    pets.bench.advance(LANDED);

    assertThat(wolf.target()).isSameAs(zombie);
    assertThat(wolf.hasEffect(Id.minecraft("speed"))).isTrue();
    assertThat(pets.bite(wolf, zombie, 4D).damage()).isCloseTo(8D, within(1.0E-9D));
    assertThat(cleave.stacks(pets.player, zombie)).isEqualTo(1);
    assertThat(pets.bite(wolf, zombie, 4D).damage()).as("only the first bite").isCloseTo(4D, within(1.0E-9D));
    assertThat(cleave.stacks(pets.player, zombie)).isEqualTo(1);
  }

  @Test
  void theThrownPetTakesNoFallDamage() {
    learn(1);
    PetMob wolf = wolf();

    gesture();
    pets.bench.advance(1);
    EntityDamageEvent fall = pets.bench.adapt.post(new EntityDamageEvent(wolf, DamageCause.FALL, Id.minecraft("fall"), 6D,
        FinalDamage.IDENTITY));

    assertThat(fall.isCancelled()).isTrue();
  }

  @Test
  void aLandingInAClaimThrowsNothing() {
    HurledHound hound = learn(1);
    PetMob wolf = wolf();
    Protector claims = new NoRegion();
    AdaptApi.protection().register(claims);
    ProjectileRef axe;
    try {
      axe = gesture();
      pets.bench.advance(1);
    } finally {
      AdaptApi.protection().unregister(claims);
    }

    assertThat(axe).isNull();
    assertThat(wolf.velocity().lengthSquared()).isZero();
    assertThat(pets.bench.ready(hound)).as("no cooldown for a refused throw").isTrue();
  }

  @Test
  void theCooldownLetsTheAxeFlyInstead() {
    HurledHound hound = learn(1);
    wolf();
    gesture();
    pets.bench.advance(1);
    PetMob second = pets.wolf(-0.5D, 0.5D);

    ProjectileRef axe = gesture();

    assertThat(pets.bench.ready(hound)).isFalse();
    assertThat(axe).isNotNull();
    assertThat(second.velocity().lengthSquared()).isZero();
    assertThat(hound.cooldownMillis(1)).isEqualTo(10_000L);
    assertThat(hound.cooldownMillis(3)).isEqualTo(6_000L);
  }

  private static final class NoRegion implements Protector {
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
      return check != ProtectionCheck.REGION;
    }
  }
}
