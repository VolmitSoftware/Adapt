package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Excavation, third ability: Clod Burst flings Clod Hurler clods off every hit on soft ground. */
class ClodBurstTest {
  private static final int GROUND = SignatureBench.Y - 1;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving lead;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillExcavation.class));
    archery = new Archery(bench);
    for (int x = -8; x <= 8; x++) {
      for (int z = 4; z <= 20; z++) {
        bench.world.set(new BlockPos(x, GROUND, z), FakeBlockState.of("grass_block"));
      }
    }
    lead = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 10.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private FakeLiving crowd(double x, double z) {
    return MutationKit.zombie(bench.world, x, SignatureBench.Y, z);
  }

  private List<FakeProjectile> clods() {
    List<FakeProjectile> clods = new ArrayList<>();
    for (EntityRef entity : bench.world.entities()) {
      if (entity instanceof FakeProjectile ball && ball.isValid() && ball.data().has(AxeThrow.FLUNG_KEY)) {
        clods.add(ball);
      }
    }
    return clods;
  }

  private void hitMob(FakeProjectile arrow, FakeLiving target) {
    arrow.moveTo(target.location().add(0D, 1D, 0D));
    bench.adapt.post(new ProjectileHitEvent(arrow, target, null, null));
  }

  @Test
  void aHitOnAMobOnGrassFlingsClodsAtTheOtherHostilesAroundItNearestFirst() {
    bench.ability("ranged", "excavation", AbilitySlot.THIRD, 1);
    crowd(2.5D, 10.5D);
    crowd(4.5D, 10.5D);
    crowd(6.5D, 10.5D);

    hitMob(archery.loose(), lead);

    assertThat(clods()).hasSize(2);
  }

  @Test
  void aMissWithinThreeBlocksOfAHostileAlsoFires() {
    bench.ability("ranged", "excavation", AbilitySlot.THIRD, 1);
    crowd(3.5D, 10.5D);
    crowd(5.5D, 10.5D);
    lead.moveTo(new Loc(bench.world, 40.5D, SignatureBench.Y, 10.5D));

    archery.hitBlock(archery.loose(), new BlockPos(1, GROUND, 11), BlockFace.UP);

    assertThat(clods()).hasSize(2);
  }

  @Test
  void aMissFartherThanThreeBlocksFromEveryHostileDoesNothing() {
    bench.ability("ranged", "excavation", AbilitySlot.THIRD, 3);
    crowd(8.5D, 10.5D);
    crowd(5.5D, 14.5D);
    lead.moveTo(new Loc(bench.world, 40.5D, SignatureBench.Y, 10.5D));

    archery.hitBlock(archery.loose(), new BlockPos(0, GROUND, 6), BlockFace.UP);

    assertThat(clods()).isEmpty();
  }

  @Test
  void theLevelSetsHowManyClodsFly() {
    bench.ability("ranged", "excavation", AbilitySlot.THIRD, 3);
    for (int i = 0; i < 6; i++) {
      crowd(2.5D + i * 0.5D, 11.5D);
    }

    hitMob(archery.loose(), lead);

    assertThat(clods()).hasSize(4);
  }

  @Test
  void clodsSkipPetsPlayersAndVillagers() {
    bench.ability("ranged", "excavation", AbilitySlot.THIRD, 3);
    FakeLiving pet = crowd(2.5D, 10.5D);
    pet.setTameOwner(bench.player.uuid());
    FakeLiving villager = new FakeLiving(Id.minecraft("villager"), new Loc(bench.world, 3.5D, SignatureBench.Y, 10.5D));
    villager.trait(EntityTrait.VILLAGER);
    bench.world.add(villager);
    bench.platform.player("Bystander", 4.5D, SignatureBench.Y, 10.5D);

    hitMob(archery.loose(), lead);

    assertThat(clods()).isEmpty();
  }

  @Test
  void anArrowFiresOnlyOnce() {
    bench.ability("ranged", "excavation", AbilitySlot.THIRD, 1);
    crowd(2.5D, 10.5D);
    crowd(4.5D, 10.5D);
    FakeProjectile arrow = archery.loose();

    hitMob(arrow, lead);
    hitMob(arrow, lead);

    assertThat(clods()).hasSize(2);
  }

  @Test
  void aMobOnStoneDoesNothing() {
    bench.ability("ranged", "excavation", AbilitySlot.THIRD, 3);
    bench.world.set(new BlockPos(0, GROUND, 10), FakeBlockState.of("stone"));
    crowd(2.5D, 10.5D);

    hitMob(archery.loose(), lead);

    assertThat(clods()).isEmpty();
  }

  @Test
  void theConfigCarriesTheLevelDamageAndTheSlowness() {
    bench.ability("ranged", "excavation", AbilitySlot.THIRD, 1);
    ClodBurst burst = bench.handler("ranged", "excavation", AbilitySlot.THIRD, ClodBurst.class);

    assertThat(burst.getConfig().damageByLevel).containsExactly(5D, 6D, 7D);
    assertThat(burst.getConfig().clodsByLevel).containsExactly(2, 3, 4);
    assertThat(burst.getConfig().slownessAmplifier).isEqualTo(1);
    assertThat(burst.getConfig().slownessTicks).isEqualTo(40);
  }
}
