package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowDecoy;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Stealth, second ability: Parry Fade slips you aside and leaves the attacker a shadow. */
class ParryFadeTest {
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
  void firstCutAfterTheSlipGetsTheBonusOnce() {
    shield.ability(AbilitySlot.SECOND, 3, ParryFade.class);
    ShieldMob attacker = ShieldMob.zombie(shield.bench.platform, 0.5D, 2.5D);
    attacker.setTarget(shield.bench.player);
    shield.parry(attacker);
    shield.bench.advance(1);
    assertThat(shield.bench.kit.hit(shield.bench.player, attacker, 5D, false).damage()).isEqualTo(10D);
    assertThat(shield.bench.kit.hit(shield.bench.player, attacker, 5D, false).damage()).isEqualTo(5D);
  }

  @Test
  void aParrySlipsYouAsideAndTheAttackerGoesForTheShadow() {
    shield.ability(AbilitySlot.SECOND, 1, ParryFade.class);
    ShieldMob attacker = ShieldMob.zombie(shield.bench.platform, 0.5D, 2.5D);
    attacker.setTarget(shield.bench.player);

    shield.parry(attacker);
    shield.bench.advance(1);

    assertThat(shield.bench.player.location().distance(origin())).isCloseTo(1D, within(0.01D));
    assertThat(StealthShadowDecoy.isDecoy(attacker.target())).isTrue();
    assertThat(attacker.target().location().distance(origin())).isLessThan(0.5D);
    assertThat(shield.bench.player.hasEffect(Id.minecraft("invisibility"))).isFalse();
    assertThat(shield.bench.adapt.post(new EntityTargetEvent(attacker, shield.bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER)).isCancelled()).isTrue();
  }

  @Test
  void theTopLevelSlipsTwoBlocks() {
    shield.ability(AbilitySlot.SECOND, 3, ParryFade.class);
    ShieldMob attacker = ShieldMob.zombie(shield.bench.platform, 0.5D, 2.5D);

    shield.parry(attacker);

    assertThat(shield.bench.player.location().distance(origin())).isCloseTo(2D, within(0.01D));
  }

  @Test
  void aPlainBlockLeavesYouWhereYouStand() {
    shield.ability(AbilitySlot.SECOND, 3, ParryFade.class);
    ShieldMob attacker = ShieldMob.zombie(shield.bench.platform, 0.5D, 2.5D);
    attacker.setTarget(shield.bench.player);

    shield.blocked(attacker, 3D);

    assertThat(attacker.target()).isSameAs(shield.bench.player);
    assertThat(shield.bench.player.location().distance(origin())).isZero();
  }

  private Loc origin() {
    return new Loc(shield.bench.world, 0.5D, 61D, 0.5D);
  }
}
