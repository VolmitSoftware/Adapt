package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SummonedBeesSicTest {
  private static final double STING = 2D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private TargetRulesTest.Mob bee;
  private TargetRulesTest.Mob zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillTaming.class));
    bee = TargetRulesTest.Mob.at(bench.platform, "bee", 1.5D);
    zombie = TargetRulesTest.Mob.at(bench.platform, "zombie", 3D);
  }

  @AfterEach
  void stop() {
    SummonedBees.forget(bench.player.uuid());
    bench.close();
  }

  @Test
  void aSiccedBeeStingsAtMostItsStingsAndKeepsItsStinger() {
    SummonedBees.sic(List.of(bee), zombie, 2);
    bench.advance(1);
    assertThat(bee.target()).isEqualTo(zombie);

    EntityDamageByEntityEvent first = sting(zombie);
    EntityDamageByEntityEvent second = sting(zombie);
    bench.advance(1);

    assertThat(first.isCancelled()).isTrue();
    assertThat(second.isCancelled()).isTrue();
    assertThat(zombie.damageTaken()).isEqualTo(STING * 2D);
    assertThat(zombie.hasEffect(Id.minecraft("poison"))).isTrue();
    assertThat(bee.target()).isNull();

    EntityDamageByEntityEvent third = sting(zombie);

    assertThat(third.isCancelled()).isFalse();
    assertThat(zombie.damageTaken()).isEqualTo(STING * 2D);
  }

  @Test
  void claimedTargetsAndPlayersAreRefused() {
    TargetRulesTest.Mob villager = TargetRulesTest.Mob.at(bench.platform, "villager", 4D);

    SummonedBees.sic(List.of(bee), villager, 3);
    SummonedBees.sic(List.of(bee), bench.player, 3);
    bench.advance(1);

    assertThat(bee.target()).isNull();
    assertThat(sting(villager).isCancelled()).isFalse();
  }

  @Test
  void aBoundBeeFollowsItsOwnerWithinTheCap() {
    TargetRulesTest.Mob second = TargetRulesTest.Mob.at(bench.platform, "bee", 2.5D);

    MobRef kept = SummonedBees.bind(bench.player, bee, 1);

    assertThat(kept).isSameAs(bee);
    assertThat(SummonedBees.isSummoned(bee)).isTrue();
    assertThat(bee.isPersistent()).isFalse();
    assertThat(SummonedBees.bind(bench.player, second, 1)).isNull();
    assertThat(SummonedBees.bind(bench.player, bee, 2)).isNull();
    assertThat(SummonedBees.bind(bench.player, zombie, 2)).isNull();
  }

  @Test
  void aBoundBeeDropsNothingAndGoesWhenItsOwnerLeaves() {
    SummonedBees.bind(bench.player, bee, 1);
    EntityDeathEvent death = new EntityDeathEvent(bee, null, null, null, DamageCause.CUSTOM,
        List.of(bench.platform.items().create(Id.minecraft("honeycomb"), 1)), 3);

    bench.adapt.post(death);

    assertThat(death.drops()).isEmpty();
    assertThat(death.droppedExp()).isZero();

    SummonedBees.forget(bench.player.uuid());
    bench.advance(1);

    assertThat(bee.isValid()).isFalse();
  }

  private EntityDamageByEntityEvent sting(LivingRef target) {
    return bench.adapt.post(new EntityDamageByEntityEvent(target, bee, bee, DamageCause.ENTITY_ATTACK,
        Id.minecraft("sting"), STING, false, FinalDamage.IDENTITY));
  }
}
