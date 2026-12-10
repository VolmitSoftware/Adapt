package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Hunter, third ability: Hide Stance shakes off distant mobs in the stance. */
class HideStanceTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "hunter", SkillHunter.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aHeldStanceDropsMobsBeyondEightBlocks() {
    HideStance hide = shield.ability(AbilitySlot.THIRD, 1, HideStance.class);
    hide.getConfig().holdMillis = 0L;
    ShieldMob far = ShieldMob.zombie(shield.bench.platform, 0.5D, 10.5D);
    ShieldMob near = ShieldMob.zombie(shield.bench.platform, 0.5D, 5.5D);
    far.setTarget(shield.bench.player);
    near.setTarget(shield.bench.player);
    stance();

    hide.onTick();
    shield.bench.advance(1);

    assertThat(far.target()).isNull();
    assertThat(near.target()).isSameAs(shield.bench.player);
  }

  @Test
  void theTopLevelDropsMobsBeyondFour() {
    HideStance hide = shield.ability(AbilitySlot.THIRD, 3, HideStance.class);
    hide.getConfig().holdMillis = 0L;
    ShieldMob near = ShieldMob.zombie(shield.bench.platform, 0.5D, 5.5D);
    near.setTarget(shield.bench.player);
    stance();

    hide.onTick();
    shield.bench.advance(1);

    assertThat(near.target()).isNull();
  }

  @Test
  void aShortStanceHidesNothing() {
    HideStance hide = shield.ability(AbilitySlot.THIRD, 3, HideStance.class);
    ShieldMob far = ShieldMob.zombie(shield.bench.platform, 0.5D, 10.5D);
    far.setTarget(shield.bench.player);
    stance();

    hide.onTick();
    shield.bench.advance(1);

    assertThat(far.target()).isSameAs(shield.bench.player);
  }

  @Test
  void aDroppedGoalMobDoesNotTakeYouBackOnItsNextGoalTick() {
    HideStance hide = shield.ability(AbilitySlot.THIRD, 1, HideStance.class);
    hide.getConfig().holdMillis = 0L;
    ShieldMob far = ShieldMob.zombie(shield.bench.platform, 0.5D, 10.5D);
    shield.bench.platform.host().animals().provoke(far, shield.bench.player);
    stance();

    hide.onTick();
    shield.bench.advance(1);
    shield.bench.platform.host().animals().tickTargeting(far);

    assertThat(far.target()).isNull();
  }

  @Test
  void aDroppedBrainMobDoesNotTakeYouBackOnItsNextTick() {
    HideStance hide = shield.ability(AbilitySlot.THIRD, 1, HideStance.class);
    hide.getConfig().holdMillis = 0L;
    ShieldMob piglin = typed("piglin", 0.5D, 10.5D);
    shield.bench.platform.host().animals().brainTarget(piglin, shield.bench.player);
    stance();

    hide.onTick();
    shield.bench.advance(1);
    shield.bench.platform.host().animals().tickTargeting(piglin);

    assertThat(piglin.target()).isNull();
  }

  @Test
  void aWardenKeepsItsTarget() {
    HideStance hide = shield.ability(AbilitySlot.THIRD, 1, HideStance.class);
    hide.getConfig().holdMillis = 0L;
    ShieldMob warden = typed("warden", 0.5D, 10.5D);
    shield.bench.platform.host().animals().brainTarget(warden, shield.bench.player);
    stance();

    hide.onTick();
    shield.bench.advance(1);
    shield.bench.platform.host().animals().tickTargeting(warden);

    assertThat(warden.target()).isSameAs(shield.bench.player);
  }

  private ShieldMob typed(String type, double x, double z) {
    ShieldMob mob = shield.bench.world.add(new ShieldMob(Id.minecraft(type), new Loc(shield.bench.world, x, SignatureBench.Y, z)));
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
    shield.bench.platform.host().track(mob);
    return mob;
  }

  private void stance() {
    shield.shield();
    shield.bench.player.setSneaking(true);
    shield.bench.player.setBlocking(true);
  }
}
