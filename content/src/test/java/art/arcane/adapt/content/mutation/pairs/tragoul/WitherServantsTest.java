package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.ServantTestRaise;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** TragOul leading Nether, second ability: Wither Servants leave Wither with every hit. */
class WitherServantsTest {
  private static final Id SKULL = Id.minecraft("wither_skeleton_skull");
  private static final Id WITHER = Id.minecraft("wither");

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
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillNether.class));
    servants = new ServantBench(bench);
  }

  @Test
  void eachHitLeavesTwoSecondsOfWitherAtTheFirstLevel() {
    bench.ability("tragoul", "nether", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("tragoul", "nether", AbilitySlot.SECOND, WitherServants.class)).isNotNull();
    ServantTestRaise.ServantTestMob servant = servants.raise(new FakeItem(SKULL, 1));
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);

    strike(servant, zombie);

    assertThat(zombie.effect(WITHER).durationTicks()).isEqualTo(40);
    assertThat(bench.player.inventory().offHand().isEmpty()).isTrue();
  }

  @Test
  void theTopLevelWithersForFourSeconds() {
    bench.ability("tragoul", "nether", AbilitySlot.SECOND, 3);
    ServantTestRaise.ServantTestMob servant = servants.raise(new FakeItem(SKULL, 1));
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);

    strike(servant, zombie);

    assertThat(zombie.effect(WITHER).durationTicks()).isEqualTo(80);
  }

  @Test
  void aServantRaisedWithoutTheSkullDoesNotWither() {
    bench.ability("tragoul", "nether", AbilitySlot.SECOND, 3);
    ServantTestRaise.ServantTestMob servant = servants.raise(FakeItem.of("rotten_flesh"));
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);

    strike(servant, zombie);

    assertThat(zombie.hasEffect(WITHER)).isFalse();
  }

  private void strike(ServantTestRaise.ServantTestMob servant, FakeLiving victim) {
    bench.adapt.post(new EntityDamageByEntityEvent(victim, servant, servant, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));
  }
}
