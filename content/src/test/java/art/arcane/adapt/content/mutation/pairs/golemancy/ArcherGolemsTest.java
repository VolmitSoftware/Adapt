package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ArcherGolemsTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillRanged.class;
  }

  @Override
  String partner() {
    return "ranged";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.FIRST;
  }

  @Test
  void aGuardianShootsOneOfYourArrowsAtAHostile() {
    FakeLiving zombie = volleyWithRecoveryChance(0D);

    assertThat(zombie.damageTaken()).isPositive();
    assertThat(bench.count(Id.minecraft("arrow"))).isEqualTo(3);
  }

  @Test
  void keptArrowRecoveryReturnsTheSpentArrow() {
    FakeLiving zombie = volleyWithRecoveryChance(1D);

    assertThat(zombie.damageTaken()).isPositive();
    assertThat(bench.count(Id.minecraft("arrow"))).isEqualTo(4);
  }

  /**
   * One level 1 volley at a zombie with four arrows in hand. A player who mutated Ranged keeps Arrow Recovery at its
   * free level, so the recovery roll is pinned to {@code chance}.
   */
  private FakeLiving volleyWithRecoveryChance(double chance) {
    learn(1);
    ArcherGolems archers = handler(ArcherGolems.class);
    archers.getConfig().recoveryChancePerLevel = chance;
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 8.5D, 0.5D);
    FakeItem arrows = FakeItem.of("arrow");
    arrows.setAmount(4);
    bench.player.inventory().addItem(arrows);

    archers.volley(bench.player, System.currentTimeMillis());
    bench.advance(2);
    return zombie;
  }

  @Test
  void withoutArrowsNothingIsShot() {
    learn(3);
    ArcherGolems archers = handler(ArcherGolems.class);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 8.5D, 0.5D);

    archers.volley(bench.player, System.currentTimeMillis());
    bench.advance(2);

    assertThat(zombie.damageTaken()).isZero();
  }
}
