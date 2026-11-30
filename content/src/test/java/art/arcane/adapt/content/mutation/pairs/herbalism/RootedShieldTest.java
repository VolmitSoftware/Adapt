package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Blocking, third ability: Rooted Shield holds firm and guards a wider arc on soil. */
class RootedShieldTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillBlocking.class));
    bench.player.setBlocking(true);
    bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 0), FakeBlockState.of("grass_block"));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void onGrassTheShieldTakesNoKnockbackAndGuardsTheSide() {
    bench.ability("herbalism", "blocking", AbilitySlot.THIRD, 1);

    EntityKnockbackEvent push = bench.adapt.post(new EntityKnockbackEvent(bench.player, EntityKnockbackEvent.Cause.ENTITY_ATTACK,
        new Vec3(0.4D, 0.3D, 0D)));

    assertThat(push.knockback()).isEqualTo(Vec3.ZERO);
    assertThat(hitFrom(3.5D, 0.5D).isCancelled()).isTrue();
  }

  @Test
  void evenTheTopLevelLeavesYourBackOpen() {
    bench.ability("herbalism", "blocking", AbilitySlot.THIRD, 3);

    assertThat(hitFrom(0.5D, -3.5D).isCancelled()).isFalse();
  }

  @Test
  void onStoneTheSideStaysOpen() {
    bench.ability("herbalism", "blocking", AbilitySlot.THIRD, 3);
    bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 0), FakeBlockState.of("stone"));

    assertThat(hitFrom(3.5D, 0.5D).isCancelled()).isFalse();
  }

  private EntityDamageByEntityEvent hitFrom(double x, double z) {
    HerbalismG1Mob zombie = HerbalismG1Mob.monster(bench.platform, Id.minecraft("zombie"), x, z);
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));
  }
}
