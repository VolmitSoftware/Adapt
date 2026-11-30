package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.platform.event.EventPriority;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Ranged, third ability: Tipped Recovery tips arrows recovered from your dosed targets. */
class TippedRecoveryTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillRanged.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void aRecoveredArrowFromAPoisonedMobComesBackTipped() {
    bench.ability("brewing", "ranged", AbilitySlot.THIRD, 1);
    TippedRecovery ability = bench.handler("brewing", "ranged", AbilitySlot.THIRD, TippedRecovery.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);
    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"), zombie.location(), zombie);

    shoot(zombie);
    bench.player.inventory().addItem(FakeItem.of("arrow"));
    bench.advance(3);

    assertThat(bench.count(Id.minecraft("tipped_arrow"))).isEqualTo(1);
    assertThat(bench.count(Id.minecraft("arrow"))).isZero();
  }

  @Test
  void anArrowRecoveryHandsBackInTheSameHitStillComesBackTipped() {
    bench.ability("brewing", "ranged", AbilitySlot.THIRD, 3);
    TippedRecovery ability = bench.handler("brewing", "ranged", AbilitySlot.THIRD, TippedRecovery.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);
    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"), zombie.location(), zombie);
    bench.adapt.bus().register(this, ProjectileHitEvent.class, EventPriority.NORMAL, false,
        (ProjectileHitEvent e) -> bench.player.inventory().addItem(FakeItem.of("arrow")));

    FakeProjectile arrow = new FakeProjectile(Id.minecraft("arrow"), zombie.location());
    arrow.setShooter(bench.player);
    BridgedPost.post(bench.adapt.bus(), () -> new ProjectileHitEvent(arrow, zombie, null, null));
    bench.advance(3);

    assertThat(bench.count(Id.minecraft("tipped_arrow"))).isEqualTo(1);
  }

  @Test
  void noRecoveryMeansNoTippedArrow() {
    bench.ability("brewing", "ranged", AbilitySlot.THIRD, 3);
    TippedRecovery ability = bench.handler("brewing", "ranged", AbilitySlot.THIRD, TippedRecovery.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);
    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"), zombie.location(), zombie);

    shoot(zombie);
    bench.advance(3);

    assertThat(bench.count(Id.minecraft("tipped_arrow"))).isZero();
  }

  @Test
  void anUndosedMobGivesPlainArrows() {
    bench.ability("brewing", "ranged", AbilitySlot.THIRD, 3);
    TippedRecovery ability = bench.handler("brewing", "ranged", AbilitySlot.THIRD, TippedRecovery.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);

    shoot(zombie);
    bench.player.inventory().addItem(FakeItem.of("arrow"));
    bench.advance(3);

    assertThat(bench.count(Id.minecraft("arrow"))).isEqualTo(1);
  }

  private void shoot(FakeLiving target) {
    FakeProjectile arrow = new FakeProjectile(Id.minecraft("arrow"), target.location());
    arrow.setShooter(bench.player);
    bench.adapt.post(new ProjectileHitEvent(arrow, target, null, null));
  }
}
