package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** Discovery leading Golemancy, third ability: Pointed Gaze sends your combat golems onto a creature you look at. */
class PointedGazeTest {
  private static final double BASE = 10D;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillGolemancy.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aHalfSecondLookSendsEveryNearbyCombatGolemAtTheCreature() {
    PointedGaze gaze = learn(1);
    DiscoveryMob zombie = DiscoveryMob.zombie(bench, 0.5D, 4.5D);
    try (DiscoveryGolems golems = new DiscoveryGolems(bench)) {
      DiscoveryMob near = golems.golem(2.5D, 0.5D);
      DiscoveryMob far = golems.golem(-10.5D, 0.5D);

      assertThat(gaze.getConfig().gazeMillis).isEqualTo(500L);
      assertThat(gaze.run(use(gaze, 1, zombie)).landed()).isTrue();

      verify(golems.brain(near)).command(eq(zombie), anyLong());
      verify(golems.brain(far)).command(eq(zombie), anyLong());
      assertThat(near.attributeValue(Attributes.MOVEMENT_SPEED)).isGreaterThan(0.25D);
    }
  }

  @Test
  void aHigherLevelReachesFartherAndHitsHarder() {
    PointedGaze gaze = learn(3);
    DiscoveryMob zombie = DiscoveryMob.zombie(bench, 0.5D, 4.5D);
    try (DiscoveryGolems golems = new DiscoveryGolems(bench)) {
      DiscoveryMob distant = golems.golem(-28.5D, 0.5D);

      assertThat(gaze.reach(3)).isGreaterThan(gaze.reach(1));
      assertThat(gaze.cooldownMillis(3)).isLessThan(gaze.cooldownMillis(1));
      assertThat(gaze.run(use(gaze, 3, zombie)).landed()).isTrue();
      verify(golems.brain(distant)).command(eq(zombie), anyLong());
      assertThat(hit(golems, distant, zombie)).isCloseTo(BASE * 1.6D, within(1.0E-9D));
    }
  }

  @Test
  void theBonusHoldsOnTheFocusOnly() {
    PointedGaze gaze = learn(1);
    DiscoveryMob zombie = DiscoveryMob.zombie(bench, 0.5D, 4.5D);
    DiscoveryMob other = DiscoveryMob.zombie(bench, 4.5D, 4.5D);
    try (DiscoveryGolems golems = new DiscoveryGolems(bench)) {
      DiscoveryMob golem = golems.golem(2.5D, 0.5D);

      assertThat(hit(golems, golem, zombie)).isCloseTo(BASE, within(1.0E-9D));
      gaze.run(use(gaze, 1, zombie));

      assertThat(hit(golems, golem, zombie)).isCloseTo(BASE * 1.3D, within(1.0E-9D));
      assertThat(hit(golems, golem, other)).isCloseTo(BASE, within(1.0E-9D));
    }
  }

  @Test
  void twoGolemsInContactSlowTheFocus() {
    PointedGaze gaze = learn(1);
    DiscoveryMob zombie = DiscoveryMob.zombie(bench, 0.5D, 4.5D);
    try (DiscoveryGolems golems = new DiscoveryGolems(bench)) {
      DiscoveryMob first = golems.golem(2.5D, 0.5D);
      DiscoveryMob second = golems.golem(3.5D, 0.5D);
      gaze.run(use(gaze, 1, zombie));

      hit(golems, first, zombie);
      assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isFalse();
      hit(golems, second, zombie);

      assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isTrue();
    }
  }

  @Test
  void aGolemOfAStrangerOrAWorkingCopperGolemIsNeverSent() {
    PointedGaze gaze = learn(1);
    DiscoveryMob zombie = DiscoveryMob.zombie(bench, 0.5D, 4.5D);
    try (DiscoveryGolems golems = new DiscoveryGolems(bench)) {
      DiscoveryMob stranger = golems.stranger(2.5D, 0.5D);

      Outcome outcome = gaze.run(use(gaze, 1, zombie));

      assertThat(outcome.landed()).isFalse();
      verify(golems.brain(stranger), never()).command(eq(zombie), anyLong());
    }
  }

  @Test
  void aPlayerWhoHasNotLearnedItSendsNothing() {
    bench.kit.mutate("discovery", "golemancy");
    PointedGaze gaze = bench.handler("discovery", "golemancy", AbilitySlot.THIRD, PointedGaze.class);
    DiscoveryMob.zombie(bench, 0.5D, 4.5D);

    gaze.onTick();
    bench.advance(2);

    assertThat(DiscoveryBench.cued(bench)).isFalse();
  }

  private PointedGaze learn(int level) {
    bench.ability("discovery", "golemancy", AbilitySlot.THIRD, level);
    return bench.handler("discovery", "golemancy", AbilitySlot.THIRD, PointedGaze.class);
  }

  private BlockUse use(PointedGaze gaze, int level, DiscoveryMob target) {
    return new BlockUse(bench.player, bench.kit.adaptation("discovery", "golemancy", AbilitySlot.THIRD), gaze.getSlot(), level,
        target, bench.player.location());
  }

  private double hit(DiscoveryGolems golems, DiscoveryMob golem, DiscoveryMob victim) {
    return bench.adapt.post(new EntityDamageByEntityEvent(victim, golem, golem, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), BASE, false, FinalDamage.IDENTITY)).damage();
  }
}
