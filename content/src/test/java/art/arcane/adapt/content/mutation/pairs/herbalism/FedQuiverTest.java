package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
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

/** Herbalism leading Ranged, third ability: Fed Quiver catches arrows Hungry Shield absorbs. */
class FedQuiverTest {
  private static final Id ARROW = Id.minecraft("arrow");

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving skeleton;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillRanged.class));
    skeleton = MutationKit.zombie(bench.world, 8.5D, SignatureBench.Y, 0.5D);
    bench.player.setFoodLevel(20);
    bench.player.setSaturation(5F);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anAbsorbedArrowLandsInYourInventory() {
    learn(1).getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    bench.upgrade("herbalism", IronStomach.class, 1);

    shoot();

    assertThat(bench.count(ARROW)).isEqualTo(1);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void aZeroChanceCatchesNothing() {
    learn(3).getConfig().chanceByLevel = new double[]{0D, 0D, 0D};
    bench.upgrade("herbalism", IronStomach.class, 1);

    shoot();

    assertThat(bench.count(ARROW)).isZero();
  }

  @Test
  void withoutTheShieldNoArrowIsCaught() {
    learn(3).getConfig().chanceByLevel = new double[]{1D, 1D, 1D};

    shoot();

    assertThat(bench.count(ARROW)).isZero();
  }

  private FedQuiver learn(int level) {
    bench.ability("herbalism", "ranged", AbilitySlot.THIRD, level);
    return bench.handler("herbalism", "ranged", AbilitySlot.THIRD, FedQuiver.class);
  }

  private void shoot() {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(ARROW, new Loc(bench.world, 1.5D, 62D, 0.5D)));
    arrow.setItem(new FakeItem(ARROW, 1));
    arrow.setShooter(skeleton);
    bench.adapt.post(new EntityDamageByEntityEvent(bench.player, arrow, skeleton, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 6D, false, FinalDamage.IDENTITY));
  }
}
