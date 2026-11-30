package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Stealth, first ability: Unseen Study makes a studied creature lose you. */
class UnseenStudyTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private DiscoveryMob zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillStealth.class));
    zombie = DiscoveryMob.zombie(bench, 0.5D, 4.5D);
    zombie.setTarget(bench.player);
    bench.player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void studyingAHunterWhileSneakingShakesItOff() {
    study(1);

    assertThat(zombie.target()).isNull();
    assertThat(retarget().isCancelled()).isTrue();
  }

  @Test
  void theTopLevelStudiesFaster() {
    UnseenStudy study = learn(3);

    assertThat(study.studyMillis(3)).isLessThan(study.studyMillis(1));
  }

  @Test
  void standingUpLeavesTheHunterOnYou() {
    bench.player.setSneaking(false);

    study(3);

    assertThat(zombie.target()).isEqualTo(bench.player);
  }

  private UnseenStudy learn(int level) {
    bench.ability("discovery", "stealth", AbilitySlot.FIRST, level);
    return bench.handler("discovery", "stealth", AbilitySlot.FIRST, UnseenStudy.class);
  }

  private void study(int level) {
    UnseenStudy study = learn(level);
    study.getConfig().studyMillisByLevel = new long[]{0L, 0L, 0L};
    study.onTick();
    bench.advance(2);
  }

  private EntityTargetEvent retarget() {
    return bench.adapt.post(new EntityTargetEvent(zombie, bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER));
  }
}
