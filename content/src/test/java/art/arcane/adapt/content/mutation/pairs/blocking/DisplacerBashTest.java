package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.blocking.BashLanded;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeMob;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Rift, second ability: Displacer Bash knocks a bashed mob through a rift. */
class DisplacerBashTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "rift", SkillRift.class);
    for (int x = -3; x <= 3; x++) {
      for (int z = -3; z <= 24; z++) {
        shield.bench.world.set(x, Y - 1, z, "dirt");
      }
    }
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aBulwarkBashThrowsAZombieEightBlocksOutAndConfusesIt() {
    DisplacerBash bash = shield.ability(AbilitySlot.SECOND, 1, DisplacerBash.class);
    FakeMob zombie = shield.bench.world.add(new FakeMob(Id.minecraft("zombie"), new Loc(shield.bench.world, 0.5D, Y, 2.5D)));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    zombie.setTarget(shield.bench.player);

    shield.bash(zombie, 4D);
    shield.bench.advance(1);

    assertThat(zombie.location().z()).isCloseTo(10.5D, within(0.01D));
    assertThat(bash.confused(zombie)).isTrue();
    assertThat(target(zombie).isCancelled()).isTrue();
    shield.bench.advance(60);
    assertThat(target(zombie).isCancelled()).isFalse();
  }

  @Test
  void theTopLevelThrowsSixteenBlocks() {
    shield.ability(AbilitySlot.SECOND, 3, DisplacerBash.class);
    FakeLiving zombie = shield.zombie(0.5D, 2.5D);

    landed(zombie);

    assertThat(zombie.location().z()).isCloseTo(18.5D, within(0.01D));
  }

  @Test
  void aWallStopsTheThrowShortAtTheLastSpotInSight() {
    shield.ability(AbilitySlot.SECOND, 1, DisplacerBash.class);
    for (int y = Y; y <= Y + 3; y++) {
      for (int x = -3; x <= 3; x++) {
        shield.bench.world.set(x, y, 8, "stone");
      }
    }
    FakeLiving zombie = shield.zombie(0.5D, 2.5D);

    landed(zombie);

    assertThat(zombie.location().z()).isCloseTo(7.5D, within(0.01D));
  }

  @Test
  void petsNamedLeashedRiddenVillagersAndGolemsAreOnlyKnockedBack() {
    shield.ability(AbilitySlot.SECOND, 3, DisplacerBash.class);
    FakeLiving wolf = mob("wolf", EntityTrait.ANIMAL, EntityTrait.TAMEABLE);
    wolf.setTameOwner(UUID.randomUUID());
    FakeLiving named = shield.zombie(0.5D, 2.5D);
    named.setCustomName("Bob", true);
    FakeLiving leashed = shield.zombie(0.5D, 2.5D);
    AdaptApi.platform().host().animals().setLeashHolder(leashed, shield.bench.player);
    FakeLiving llama = mob("llama", EntityTrait.ANIMAL);
    AdaptApi.platform().host().animals().setLeashHolder(llama, shield.bench.player);
    FakeLiving skeleton = mob("skeleton", EntityTrait.MONSTER, EntityTrait.ENEMY, EntityTrait.SKELETON);
    mob("horse", EntityTrait.ANIMAL, EntityTrait.HORSE).addPassenger(skeleton);
    FakeLiving villager = mob("villager", EntityTrait.VILLAGER);
    FakeLiving golem = mob("iron_golem", EntityTrait.GOLEM, EntityTrait.ENEMY);

    for (FakeLiving creature : List.of(wolf, named, leashed, llama, skeleton, villager, golem)) {
      landed(creature);
      assertThat(creature.location().z()).as(creature.type().toString()).isCloseTo(2.5D, within(0.01D));
    }
  }

  @Test
  void aClaimThatRefusesTheLandingLeavesTheMobWhereTheBashHitIt() {
    shield.ability(AbilitySlot.SECOND, 1, DisplacerBash.class);
    FakeLiving zombie = shield.zombie(0.5D, 2.5D);
    Protector claim = new ClaimPastTheTarget();
    AdaptApi.protection().register(claim);
    try {
      landed(zombie);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(zombie.location().z()).isCloseTo(2.5D, within(0.01D));
  }

  @Test
  void withoutTheMutationABashMovesNothing() {
    FakeLiving zombie = shield.zombie(0.5D, 2.5D);

    shield.bash(zombie, 4D);
    shield.bench.advance(1);

    assertThat(zombie.location().z()).isCloseTo(2.5D, within(0.01D));
  }

  private void landed(FakeLiving target) {
    shield.learn("blocking", BlockingBulwarkBash.class, 5);
    BashLanded.post(shield.bench.player, target, BashLanded.Source.BULWARK_BASH);
    shield.bench.advance(1);
  }

  private FakeLiving mob(String type, EntityTrait... traits) {
    FakeLiving creature = new FakeLiving(Id.minecraft(type), new Loc(shield.bench.world, 0.5D, Y, 2.5D));
    for (EntityTrait trait : traits) {
      creature.trait(trait);
    }
    return shield.bench.world.add(creature);
  }

  private EntityTargetEvent target(FakeLiving mob) {
    return shield.bench.adapt.post(new EntityTargetEvent(mob, shield.bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER));
  }

  /** Refuses every check more than four blocks north of the player. */
  private static final class ClaimPastTheTarget implements Protector {
    @Override
    public String name() {
      return "claim";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return location == null || location.z() < 4D;
    }
  }
}
