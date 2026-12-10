package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.BlockingBastionStance;
import art.arcane.adapt.content.adaptation.ranged.RangedHeavyDraw;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Ranged leading Blocking, first ability: Pavise Archer shoots and shelters from a planted shield stance. */
class PaviseArcherTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillBlocking.class));
    archery = new Archery(bench);
    bench.player.inventory().setOffHand(new FakeItem(ArrowShots.SHIELD, 1));
    bench.player.setSneaking(true);
    bench.player.setOnGround(true);
    bench.player.setVelocity(Vec3.ZERO);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aStanceArrowGetsHalfOfHeavyDrawsBonusAtTheFirstLevel() {
    bench.ability("ranged", "blocking", AbilitySlot.FIRST, 1);
    RangedHeavyDraw heavy = PairAbility.owned(RangedHeavyDraw.ID, RangedHeavyDraw.class);
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);

    EntityDamageByEntityEvent hit = archery.hit(archery.loose(), zombie, 10D);

    assertThat(hit.damage()).isCloseTo(10D * (1D + (0.5D * heavy.getDamageBonus(1))), within(1.0E-9D));
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void drawingInTheStanceKeepsBastionStancesProjectileCover() {
    bench.ability("ranged", "blocking", AbilitySlot.FIRST, 3);
    BlockingBastionStance bastion = archery.learn("blocking", BlockingBastionStance.ID, BlockingBastionStance.class, 1);
    bench.player.setActiveItem(bench.player.inventory().mainHand());
    FakeLiving skeleton = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
    FakeProjectile incoming = bench.world.add(new FakeProjectile(ArrowShots.ARROW, bench.player.location()));
    incoming.setShooter(skeleton);

    EntityDamageByEntityEvent hit = bench.adapt.post(new EntityDamageByEntityEvent(bench.player, incoming, skeleton,
        DamageCause.PROJECTILE, Id.minecraft("arrow"), 10D, false, FinalDamage.IDENTITY));

    assertThat(hit.damage()).isCloseTo(10D * (1D - bastion.getProjectileReduction(1)), within(1.0E-9D));
  }

  @Test
  void movingOrStandingWithoutTheShieldShootsOrdinaryArrows() {
    bench.ability("ranged", "blocking", AbilitySlot.FIRST, 3);
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
    Loc here = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, here, here.add(0.3D, 0D, 0D)));

    assertThat(archery.hit(archery.loose(), zombie, 10D).damage()).isEqualTo(10D);

    bench.player.setVelocity(Vec3.ZERO);
    bench.player.inventory().setOffHand(FakeItem.empty());
    assertThat(archery.hit(archery.loose(), zombie, 10D).damage()).isEqualTo(10D);
  }

  @Test
  void aSneakWalkerIsNotPlantedThoughTheServerHoldsNoWalkingVelocityAndThisTickBroughtNoMove() {
    bench.ability("ranged", "blocking", AbilitySlot.FIRST, 3);
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
    bench.player.setVelocity(Vec3.ZERO);
    Loc here = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, here, here.add(0.065D, 0D, 0D)));
    bench.player.setMovement(Vec3.ZERO);

    assertThat(archery.hit(archery.loose(), zombie, 10D).damage()).isEqualTo(10D);
  }
}
