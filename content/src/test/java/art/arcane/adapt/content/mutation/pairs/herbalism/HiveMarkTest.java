package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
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

/** Herbalism leading Ranged, first ability: Hive Mark sends nearby bees after the mob you shot. */
class HiveMarkTest {
  private static final Id BEE = Id.minecraft("bee");

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillRanged.class));
    zombie = MutationKit.zombie(bench.world, 6.5D, 61D, 0.5D);
    zombie.setHealth(20D);
    bench.player.holding(new FakeItem(Id.minecraft("dandelion"), 1));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void beesBesideTheShotMobStingIt() {
    learn(1);
    HerbalismG3Mob.animal(bench.platform, BEE, 6.5D, 1.5D);

    shoot();

    assertThat(zombie.health()).isLessThan(20D);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void beesComeBackWhenTheChaseEnds() {
    learn(1);
    HerbalismG3Mob bee = HerbalismG3Mob.animal(bench.platform, BEE, 6.5D, 1.5D);

    shoot();
    bench.advance(100);

    assertThat(bee.velocity().x()).as("pushed back toward the player at x 0.5").isNegative();
  }

  @Test
  void withoutAFlowerTheBeesStay() {
    learn(3);
    bench.player.holding(new FakeItem(Id.minecraft("stick"), 1));
    HerbalismG3Mob bee = HerbalismG3Mob.animal(bench.platform, BEE, -3.5D, 0.5D);

    shoot();
    bench.advance(40);

    assertThat(bee.velocity().lengthSquared()).isZero();
  }

  private void learn(int level) {
    bench.ability("herbalism", "ranged", AbilitySlot.FIRST, level);
    assertThat(bench.handler("herbalism", "ranged", AbilitySlot.FIRST, HiveMark.class)).isNotNull();
    bench.upgrade("herbalism", Wildgrowth.class, 1);
  }

  private void shoot() {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(bench.world, 6D, 62D, 0.5D)));
    arrow.setShooter(bench.player);
    bench.adapt.post(new EntityDamageByEntityEvent(zombie, arrow, bench.player, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY));
  }
}
