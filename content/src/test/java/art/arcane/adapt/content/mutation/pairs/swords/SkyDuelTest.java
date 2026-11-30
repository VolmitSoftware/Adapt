package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Agility, first ability: Sky Duel holds you in the air on sword hits. */
class SkyDuelTest {
  @TempDir
  Path data;

  private LungeBench swords;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    swords = new LungeBench(data, List.of(SkillSwords.class, SkillAgility.class));
    zombie = MutationKit.zombie(swords.bench.world, 0.5D, 61D, 2.5D);
    swords.bench.player.setOnGround(false);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void anAirborneSwordHitStopsTheFallForAMoment() {
    swords.bench.ability("swords", "agility", AbilitySlot.FIRST, 1);
    assertThat(swords.bench.handler("swords", "agility", AbilitySlot.FIRST, SkyDuel.class)).isNotNull();
    fall();

    swords.bench.kit.hit(swords.bench.player, zombie, 4D, false);
    assertThat(swords.bench.player.velocity().y()).isZero();
    fall();
    swords.bench.advance(1);

    assertThat(swords.bench.player.velocity().y()).isZero();
  }

  @Test
  void theFirstLevelHoversTwicePerAirtime() {
    swords.bench.ability("swords", "agility", AbilitySlot.FIRST, 1);
    swords.bench.kit.hit(swords.bench.player, zombie, 4D, false);
    swords.bench.kit.hit(swords.bench.player, zombie, 4D, false);
    fall();

    swords.bench.kit.hit(swords.bench.player, zombie, 4D, false);

    assertThat(swords.bench.player.velocity().y()).isNegative();
  }

  @Test
  void aHitOnTheGroundDoesNotHover() {
    swords.bench.ability("swords", "agility", AbilitySlot.FIRST, 3);
    swords.bench.player.setOnGround(true);
    fall();

    swords.bench.kit.hit(swords.bench.player, zombie, 4D, false);

    assertThat(swords.bench.player.velocity().y()).isNegative();
  }

  @Test
  void aPlayerWhoHasNotLearnedItKeepsFalling() {
    swords.bench.kit.mutate("swords", "agility");
    fall();

    swords.bench.kit.hit(swords.bench.player, zombie, 4D, false);

    assertThat(swords.bench.player.velocity().y()).isNegative();
  }

  private void fall() {
    swords.bench.player.setVelocity(new Vec3(0D, -0.5D, 0D));
  }
}
