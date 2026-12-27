package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.SwordsLungeStrike;
import art.arcane.adapt.content.mutation.pairs.ClosedLanding;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.value.Vec3;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Rift, third ability: Behind You blinks a riposte behind the target. */
class BehindYouTest {
  @TempDir
  Path data;

  private RiposteBench swords;

  @BeforeEach
  void start() {
    swords = new RiposteBench(data, SkillRift.class, "rift", AbilitySlot.THIRD);
    swords.floor(8);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aRiposteCannotEnterAClaimBehindTheAttacker() {
    swords.ability(3);
    swords.armByBlock();
    ClosedLanding.past(swords.zombie.location().z() + 0.5D, () -> {
      swords.hit(swords.zombie, 4D);
      swords.bench.advance(1);
      return null;
    });
    assertThat(swords.bench.player.location().z()).isEqualTo(0.5D);
  }

  @Test
  void aRiposteBlinksYouBehindTheTarget() {
    swords.ability(1);
    assertThat(swords.handler(BehindYou.class)).isNotNull();
    swords.armByBlock();

    swords.hit(swords.zombie, 4D);
    swords.bench.advance(1);

    assertThat(swords.bench.player.location().z()).isGreaterThan(swords.zombie.location().z() + 1.5D);
  }

  @Test
  void theTopLevelLandsFartherBehind() {
    swords.ability(3);
    swords.armByBlock();

    swords.hit(swords.zombie, 4D);
    swords.bench.advance(1);

    assertThat(swords.bench.player.location().z()).isGreaterThan(swords.zombie.location().z() + 3.5D);
  }

  @Test
  void lungeStrikeDoesNotPushYouOnFromThere() {
    swords.ability(1);
    swords.learn("swords", SwordsLungeStrike.ID, SwordsLungeStrike.class, 1);
    swords.armByBlock();
    swords.bench.player.setSprinting(true);

    swords.hit(swords.zombie, 4D);
    swords.bench.advance(5);

    assertThat(swords.bench.player.location().z()).isGreaterThan(swords.zombie.location().z() + 1.5D);
    assertThat(swords.bench.player.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(swords.bench.profile.getData().getStat("swords.lunge-strike.lunges")).isZero();
  }

  @Test
  void aPlainHitLeavesYouWhereYouStand() {
    swords.ability(3);
    swords.riposteWindow();

    swords.hit(swords.zombie, 4D);
    swords.bench.advance(1);

    assertThat(swords.bench.player.location().z()).isEqualTo(0.5D);
  }
}
