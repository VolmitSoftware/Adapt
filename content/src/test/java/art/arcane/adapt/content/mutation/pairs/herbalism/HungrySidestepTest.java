package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Agility, second ability: Hungry Sidestep knocks you aside when Hungry Shield takes a hit. */
class HungrySidestepTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillAgility.class));
    zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    bench.player.setFoodLevel(20);
    bench.player.setSaturation(5F);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anAbsorbedMeleeHitPushesYouSideways() {
    learn(1);
    bench.upgrade("herbalism", IronStomach.class, 1);

    hit();

    Vec3 push = bench.player.velocity();
    assertThat(Math.abs(push.z())).isGreaterThan(Math.abs(push.x()));
    assertThat(Math.abs(push.z())).isEqualTo(1.5D * 0.35D, org.assertj.core.api.Assertions.within(1.0E-9D));
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelPushesFurther() {
    learn(3);
    bench.upgrade("herbalism", IronStomach.class, 1);

    hit();

    assertThat(Math.abs(bench.player.velocity().z())).isEqualTo(2.5D * 0.35D, org.assertj.core.api.Assertions.within(1.0E-9D));
  }

  @Test
  void withoutTheShieldNothingHappens() {
    learn(3);

    hit();

    assertThat(bench.player.velocity().z()).isZero();
  }

  private void learn(int level) {
    bench.ability("herbalism", "agility", AbilitySlot.SECOND, level);
    assertThat(bench.handler("herbalism", "agility", AbilitySlot.SECOND, HungrySidestep.class)).isNotNull();
  }

  private void hit() {
    bench.adapt.post(new EntityDamageByEntityEvent(bench.player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 6D, false, FinalDamage.IDENTITY));
  }
}
