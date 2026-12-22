package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.blocking.upgraded.LivingWall;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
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

/** Taming leading Blocking, second ability: the pack is covered behind your shield and pulled behind your wall. */
class PhalanxTest {
  @TempDir
  Path data;

  private PetBench pets;
  private LivingWall wall;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillBlocking.class, "blocking", AbilitySlot.SECOND);
    pets.player.inventory().setOffHand(FakeItem.tool("shield", 336));
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  private void ready(int level) {
    pets.learn(level);
    wall = pets.upgrade("blocking", LivingWall.class, 1);
  }

  private double bitten(PetMob wolf) {
    return pets.bite(pets.enemy("zombie", 3.5D, 0.5D), wolf, 10D).damage();
  }

  @Test
  void aPetNearYouTakesLessWhileYourShieldIsUp() {
    ready(1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    pets.player.setBlocking(true);

    assertThat(bitten(wolf)).isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void aHigherLevelCutsMoreAndCoversFarther() {
    ready(3);
    PetMob wolf = pets.wolf(11.5D, 0.5D);
    pets.player.setBlocking(true);

    assertThat(bitten(wolf)).isCloseTo(3D, within(1.0E-9D));
  }

  @Test
  void withTheShieldDownOrThePetOutOfRangeTheHitIsWhole() {
    ready(1);
    PetMob near = pets.wolf(1.5D, 0.5D);
    PetMob far = pets.wolf(12.5D, 0.5D);

    assertThat(bitten(near)).isEqualTo(10D);
    pets.player.setBlocking(true);
    assertThat(bitten(far)).isEqualTo(10D);
  }

  @Test
  void aCoveredPetIsNotKnockedBackAndAnUncoveredOneIs() {
    ready(1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    pets.player.setBlocking(true);
    bitten(wolf);

    assertThat(knock(wolf)).isTrue();
    pets.player.setBlocking(false);
    PetMob other = pets.wolf(2.5D, 0.5D);
    assertThat(knock(other)).isFalse();
  }

  @Test
  void anotherPlayersPetGetsNoCover() {
    ready(1);
    PlayerRef stranger = pets.bench.platform.player("Stranger", 5.5D, 61D, 5.5D);
    PetMob theirs = PetMob.animal(pets.bench.platform, Id.minecraft("wolf"), 1.5D, 0.5D);
    theirs.trait(art.arcane.adapt.platform.entity.EntityTrait.TAMEABLE);
    theirs.setTameOwner(stranger.uuid());
    pets.player.setBlocking(true);

    assertThat(bitten(theirs)).isEqualTo(10D);
  }

  @Test
  void plantingTheWallPullsFarPetsBehindItAndCoversThemWhileItStands() {
    ready(1);
    PetMob far = pets.wolf(0.5D, 9.5D);
    PetMob out = pets.wolf(0.5D, 40.5D);
    plant();

    LivingWall.Span span = wall.span(pets.player.uuid());
    assertThat(span).isNotNull();
    Vec3 front = span.facing().withY(0D).normalize();
    assertThat(far.location().position().subtract(span.center().position()).withY(0D).dot(front)).isNegative();
    assertThat(out.location().z()).isEqualTo(40.5D);
    assertThat(bitten(far)).isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void noPetIsPulledIntoARegionTheOwnerMayNotUse() {
    ready(1);
    PetMob far = pets.wolf(0.5D, 9.5D);
    Protector claims = new NoRegion();
    AdaptApi.protection().register(claims);
    try {
      plant();
    } finally {
      AdaptApi.protection().unregister(claims);
    }

    assertThat(far.location().z()).isEqualTo(9.5D);
  }

  private boolean knock(PetMob wolf) {
    return pets.bench.adapt.post(new EntityKnockbackEvent(wolf, EntityKnockbackEvent.Cause.ENTITY_ATTACK,
        new Vec3(1D, 0D, 0D))).isCancelled();
  }

  private void plant() {
    pets.player.setBlocking(true);
    pets.player.setSneaking(true);
    pets.bench.adapt.post(new PlayerToggleSneakEvent(pets.player, true));
    pets.bench.advance(25);
    pets.player.setSneaking(false);
    pets.bench.adapt.post(new PlayerToggleSneakEvent(pets.player, false));
    pets.player.setBlocking(false);
    pets.bench.advance(5);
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
