package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;

class ShruggedWitherTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillRanged.class, "ranged");
  }

  @AfterEach
  void stop() {
    nether.close();
  }
  private static final Id WITHER = Id.minecraft("wither");

  @Test
  void shruggingOffWitherChargesYourNextArrow() {
    nether.learn(AbilitySlot.THIRD, 1, ShruggedWither.class);
    nether.bench.platform.host().effect(WITHER, EffectCategory.HARMFUL, false);
    shrug();

    FakeLiving first = nether.zombie(4D, 0.5D);
    FakeLiving second = nether.zombie(5D, 0.5D);
    strike(first);
    strike(second);

    assertThat(first.hasEffect(WITHER)).isTrue();
    assertThat(second.hasEffect(WITHER)).isFalse();
  }

  @Test
  void theTopLevelChargesThreeArrows() {
    nether.learn(AbilitySlot.THIRD, 3, ShruggedWither.class);
    nether.bench.platform.host().effect(WITHER, EffectCategory.HARMFUL, false);
    shrug();

    FakeLiving third = nether.zombie(4D, 0.5D);
    strike(nether.zombie(5D, 0.5D));
    strike(nether.zombie(6D, 0.5D));
    strike(third);

    assertThat(third.hasEffect(WITHER)).isTrue();
  }

  @Test
  void witherThatLandsChargesNothing() {
    nether.learn(AbilitySlot.THIRD, 3, ShruggedWither.class);
    nether.bench.platform.host().effect(WITHER, EffectCategory.HARMFUL, false);
    NetherBench.disable(Id.adapt("nether/wither_resist"));
    nether.bench.adapt.post(new EntityDamageEvent(nether.bench.player, DamageCause.WITHER, Id.minecraft("wither"), 1D,
        FinalDamage.IDENTITY));
    FakeLiving zombie = nether.zombie(4D, 0.5D);

    strike(zombie);

    assertThat(zombie.hasEffect(WITHER)).isFalse();
  }

  @Test
  void dyingDropsTheCharge() {
    nether.learn(AbilitySlot.THIRD, 3, ShruggedWither.class);
    nether.bench.platform.host().effect(WITHER, EffectCategory.HARMFUL, false);
    shrug();
    nether.bench.adapt.post(new PlayerDeathEvent(nether.bench.player, null, null, null, DamageCause.WITHER,
        new ArrayList<>(), 0, false, false, 0, 0, 0));
    FakeLiving zombie = nether.zombie(4D, 0.5D);

    strike(zombie);

    assertThat(zombie.hasEffect(WITHER)).isFalse();
  }

  private void shrug() {
    EntityDamageEvent wither = new EntityDamageEvent(nether.bench.player, DamageCause.WITHER, Id.minecraft("wither"), 1D,
        FinalDamage.IDENTITY);
    wither.setCancelled(true);
    nether.bench.adapt.post(wither);
  }

  private void strike(FakeLiving target) {
    FakeProjectile arrow = nether.bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(nether.bench.world, 0.5D, SignatureBench.Y + 1.5D, 1.5D)));
    arrow.trait(EntityTrait.ARROW);
    arrow.setShooter(nether.bench.player);
    nether.bench.adapt.post(new ProjectileLaunchEvent(arrow));
    nether.bench.adapt.post(new EntityDamageByEntityEvent(target, arrow, nether.bench.player, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 3D, false, FinalDamage.IDENTITY));
  }
}
