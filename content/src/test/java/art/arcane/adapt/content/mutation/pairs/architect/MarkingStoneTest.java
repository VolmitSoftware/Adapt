package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.content.adaptation.architect.ArchitectBrickbat;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.engine.fx.ViewerGlowPort;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Architect leading Hunter, third ability: Marking Stone turns a Brickbat hit into a mark with a ramp head start. */
class MarkingStoneTest {
  @TempDir
  Path data;

  private ArchitectRig rig;
  private final ViewerGlowPort glow = mock(ViewerGlowPort.class);

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "hunter", SkillHunter.class);
    when(glow.isAvailable()).thenReturn(true);
    AdaptPorts.install(ViewerGlowPort.class, glow);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(ViewerGlowPort.class);
    rig.close();
  }

  private void arm(int level) {
    rig.learn(AbilitySlot.THIRD, level, MarkingStone.class);
    rig.brickbat(5, "stone", 5);
  }

  private void readyBrickbat() {
    try {
      Field field = ArchitectBrickbat.class.getDeclaredField("cooldowns");
      field.setAccessible(true);
      ((Cooldowns) field.get(rig.adaptationOf("architect", ArchitectBrickbat.class))).clear(rig.bench.player.uuid());
    } catch (ReflectiveOperationException e) {
      throw new AssertionError(e);
    }
  }

  private EntityDamageByEntityEvent melee(EntityRef victim, double damage) {
    return rig.bench.adapt.post(new EntityDamageByEntityEvent(victim, rig.bench.player, rig.bench.player,
        DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), damage, false, FinalDamage.IDENTITY));
  }

  @Test
  void aBrickHitOpensTheApexRampSeveralStacksUp() {
    arm(1);
    ApexPredator apex = rig.bench.upgrade("hunter", ApexPredator.class, 1);
    FakeLiving zombie = rig.zombie(0.5D, 61D, 3.5D);

    rig.throwAt(zombie);

    int stacks = apex.ramps.stacks(rig.bench.player.uuid(), zombie.uuid(), apex.getDecayMillis(), System.currentTimeMillis());
    assertThat(stacks).isEqualTo(Math.min(3, apex.getRampCap(1)));
  }

  @Test
  void theHeadStartGrowsWithTheLevel() {
    arm(3);
    ApexPredator apex = rig.bench.upgrade("hunter", ApexPredator.class, 3);
    FakeLiving zombie = rig.zombie(0.5D, 61D, 3.5D);

    rig.throwAt(zombie);

    int stacks = apex.ramps.stacks(rig.bench.player.uuid(), zombie.uuid(), apex.getDecayMillis(), System.currentTimeMillis());
    assertThat(stacks).isEqualTo(Math.min(5, apex.getRampCap(3)));
  }

  @Test
  void withoutARampYourHitsOnTheMarkedMobDealTheFallbackBonus() {
    arm(1);
    FakeLiving zombie = rig.zombie(0.5D, 61D, 3.5D);

    rig.throwAt(zombie);

    assertThat(melee(zombie, 4D).damage()).isEqualTo(4.6D);
  }

  @Test
  void theFallbackBonusGrowsWithTheLevel() {
    arm(3);
    FakeLiving zombie = rig.zombie(0.5D, 61D, 3.5D);

    rig.throwAt(zombie);

    assertThat(melee(zombie, 4D).damage()).isEqualTo(5D);
  }

  @Test
  void onlyOneMobIsMarkedAtATime() {
    arm(1);
    FakeLiving first = rig.zombie(0.5D, 61D, 3.5D);
    FakeLiving second = rig.zombie(1.5D, 61D, 3.5D);

    rig.throwAt(first);
    readyBrickbat();
    rig.throwAt(second);

    verify(glow).unset(any(), eq(first.uuid()), anyInt(), eq(rig.bench.player));
    assertThat(melee(first, 4D).damage()).isEqualTo(4D);
    assertThat(melee(second, 4D).damage()).isEqualTo(4.6D);
  }

  @Test
  void theOutlineIsPrivateToTheThrower() {
    arm(1);
    FakeLiving zombie = rig.zombie(0.5D, 61D, 3.5D);

    rig.throwAt(zombie);

    verify(glow).setFor(any(), eq(zombie), eq(rig.bench.player), any(Rgb.class), anyInt());
    assertThat(zombie.hasEffect(Id.minecraft("glowing"))).isFalse();
    assertThat(zombie.isGlowing()).isFalse();
  }

  @Test
  void aStalkersTrailStartsOnTheMarkedMob() {
    arm(1);
    StalkersTrail trail = rig.bench.upgrade("hunter", StalkersTrail.class, 1);
    FakeLiving zombie = rig.zombie(0.5D, 61D, 3.5D);

    rig.throwAt(zombie);

    assertThat(trail.trailedBy(rig.bench.player, 64D)).contains(zombie);
  }

  @Test
  void aBrickThatMissesMarksNothing() {
    arm(1);
    FakeLiving zombie = rig.zombie(0.5D, 61D, 3.5D);

    rig.throwAtGround(zombie);

    verify(glow, never()).setFor(any(), any(), any(), any(Rgb.class), anyInt());
    assertThat(melee(zombie, 4D).damage()).isEqualTo(4D);
  }
}
