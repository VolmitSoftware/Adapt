package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.ServantTestRaise;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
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

/** TragOul leading Ranged, second ability: Servant Quiver pays servant shots from your arrows and stamps them. */
class ServantQuiverTest {
  private static final Id ARROW = Id.minecraft("arrow");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id LEVITATION = Id.minecraft("levitation");

  @TempDir
  Path data;

  private SignatureBench bench;
  private ServantBench servants;

  @AfterEach
  void stop() {
    bench.close();
  }

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillRanged.class));
    servants = new ServantBench(bench);
  }

  @Test
  void twoShotsSpendOneArrowAndPierceAtTheFirstLevel() {
    bench.ability("tragoul", "ranged", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("tragoul", "ranged", AbilitySlot.SECOND, ServantQuiver.class)).isNotNull();
    bench.player.inventory().addItem(new FakeItem(ARROW, 2));
    ServantTestRaise.ServantTestMob servant = servants.servantAt(2.5D, 0.5D);

    FakeProjectile first = shoot(servant);
    FakeProjectile second = shoot(servant);

    assertThat(first.pierceLevel()).isEqualTo(1);
    assertThat(second.pierceLevel()).isEqualTo(1);
    assertThat(bench.count(ARROW)).isEqualTo(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 6.5D, 61D, 0.5D);
    bench.adapt.post(new ProjectileHitEvent(first, zombie, null, null));
    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void theTopLevelPinsAndFloats() {
    bench.ability("tragoul", "ranged", AbilitySlot.SECOND, 3);
    bench.player.inventory().addItem(new FakeItem(ARROW, 1));
    ServantTestRaise.ServantTestMob servant = servants.servantAt(2.5D, 0.5D);
    FakeLiving zombie = MutationKit.zombie(bench.world, 6.5D, 61D, 0.5D);

    bench.adapt.post(new ProjectileHitEvent(shoot(servant), zombie, null, null));

    assertThat(zombie.hasEffect(SLOWNESS)).isTrue();
    assertThat(zombie.hasEffect(LEVITATION)).isTrue();
  }

  @Test
  void withoutArrowsTheServantShootsPlainShots() {
    bench.ability("tragoul", "ranged", AbilitySlot.SECOND, 3);
    ServantTestRaise.ServantTestMob servant = servants.servantAt(2.5D, 0.5D);

    assertThat(shoot(servant).pierceLevel()).isZero();
  }

  private FakeProjectile shoot(ServantTestRaise.ServantTestMob servant) {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(ARROW, new Loc(bench.world, 2.5D, 62D, 0.5D)));
    arrow.setShooter(servant);
    bench.adapt.post(new EntityShootBowEvent(servant, FakeItem.of("bow"), FakeItem.of("arrow"), arrow, Hand.MAIN_HAND,
        1F, false));
    return arrow;
  }
}
