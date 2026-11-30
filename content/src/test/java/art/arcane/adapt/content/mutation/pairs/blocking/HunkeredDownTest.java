package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Stealth, first ability: Hunkered Down hides you from mobs in Bastion Stance. */
class HunkeredDownTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "stealth", SkillStealth.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void afterASecondInTheStanceMobsLoseTrack() throws InterruptedException {
    HunkeredDown hunker = shield.ability(AbilitySlot.FIRST, 1, HunkeredDown.class);
    ShieldMob mob = ShieldMob.zombie(shield.bench.platform, 0.5D, 8D);
    mob.setTarget(shield.bench.player);
    stance();
    hunker.onTick();
    shield.bench.advance(1);
    assertThat(mob.target()).isSameAs(shield.bench.player);

    Thread.sleep(1_050L);
    hunker.onTick();
    shield.bench.advance(1);

    assertThat(mob.target()).isNull();
    assertThat(shield.bench.adapt.post(new EntityTargetEvent(mob, shield.bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER)).isCancelled()).isTrue();
  }

  @Test
  void theTopLevelMakesArrowsFromBehindMiss() {
    shield.ability(AbilitySlot.FIRST, 3, HunkeredDown.class);
    stance();
    ShieldMob archer = ShieldMob.zombie(shield.bench.platform, 0.5D, -8D);
    FakeProjectile arrow = shield.bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(shield.bench.world, 0.5D, SignatureBench.Y + 1D, -0.5D)));
    arrow.setShooter(archer);
    arrow.setVelocity(new Vec3(0, 0, 1));

    EntityDamageByEntityEvent hit = shield.bench.adapt.post(new EntityDamageByEntityEvent(shield.bench.player, arrow, archer,
        DamageCause.PROJECTILE, Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY));

    assertThat(hit.isCancelled()).isTrue();
  }

  @Test
  void aMobThatIsHittingYouKeepsItsTarget() throws InterruptedException {
    HunkeredDown hunker = shield.ability(AbilitySlot.FIRST, 3, HunkeredDown.class);
    ShieldMob mob = ShieldMob.zombie(shield.bench.platform, 0.5D, 2.5D);
    mob.setTarget(shield.bench.player);
    stance();
    shield.blocked(mob, 3D);
    hunker.onTick();
    Thread.sleep(600L);
    hunker.onTick();
    shield.bench.advance(1);

    assertThat(mob.target()).isSameAs(shield.bench.player);
  }

  private void stance() {
    shield.shield();
    shield.bench.player.setSneaking(true);
    shield.bench.player.setBlocking(true);
  }
}
