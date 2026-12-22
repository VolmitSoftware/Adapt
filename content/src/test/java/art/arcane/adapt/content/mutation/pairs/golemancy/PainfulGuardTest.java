package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Golemancy leading TragOul, third ability: Painful Guard drains what hits a Guardian into the golem. */
class PainfulGuardTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private GolemRig rig;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillGolemancy.class, SkillTragOul.class));
    rig = new GolemRig(bench);
  }

  @AfterEach
  void stop() {
    rig.close();
    bench.close();
  }

  @Test
  void aMobThatHitsAGuardianLosesHealthAndTheGolemTakesIt() {
    bench.ability("golemancy", "tragoul", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("golemancy", "tragoul", AbilitySlot.THIRD, PainfulGuard.class)).isNotNull();
    GolemRig.Golem guardian = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    guardian.mob().setHealth(50D);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);

    hit(guardian.mob(), zombie);
    bench.advance(2);

    assertThat(zombie.damageTaken()).isCloseTo(1.5D, within(1.0E-9D));
    assertThat(guardian.mob().health()).isCloseTo(51.5D, within(1.0E-9D));
  }

  @Test
  void theTopLevelDrainsThreeHealth() {
    bench.ability("golemancy", "tragoul", AbilitySlot.THIRD, 3);
    GolemRig.Golem guardian = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);

    hit(guardian.mob(), zombie);
    bench.advance(2);

    assertThat(zombie.damageTaken()).isCloseTo(3D, within(1.0E-9D));
  }

  @Test
  void aGolemWithoutAGuardianCoreDrainsNothing() {
    bench.ability("golemancy", "tragoul", AbilitySlot.THIRD, 3);
    GolemRig.Golem gatherer = rig.golem(GolemBody.IRON, GolemCoreType.GATHERER, 3.5D, 0.5D);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);

    hit(gatherer.mob(), zombie);
    bench.advance(2);

    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void anOwnerWhoHasNotLearnedItDrainsNothing() {
    bench.kit.mutate("golemancy", "tragoul");
    GolemRig.Golem guardian = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);

    hit(guardian.mob(), zombie);
    bench.advance(2);

    assertThat(zombie.damageTaken()).isZero();
  }

  private void hit(EntityRef golem, EntityRef attacker) {
    bench.adapt.post(new EntityDamageByEntityEvent(golem, attacker, attacker, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"),
        4D, false, FinalDamage.IDENTITY));
  }
}
