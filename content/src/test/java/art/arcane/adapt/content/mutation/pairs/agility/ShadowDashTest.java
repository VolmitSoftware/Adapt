package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillStealth;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Agility leading Stealth, second ability: Shadow Dash shakes off hunters when dashing unseen. */
class ShadowDashTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillStealth.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anInvisibleDashLosesNearbyHunters() {
    learn(1);
    AgilityMob near = hunter(4.5D);
    AgilityMob far = hunter(12.5D);
    bench.player.setInvisible(true);

    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);

    assertThat(near.target()).isNull();
    assertThat(far.target()).isNotNull();
  }

  @Test
  void theTopLevelReachesFarther() {
    learn(3);
    AgilityMob hunter = hunter(9.5D);
    bench.player.setInvisible(true);

    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);

    assertThat(hunter.target()).isNull();
  }

  @Test
  void aVisibleDashKeepsTheHunters() {
    learn(3);
    AgilityMob hunter = hunter(4.5D);

    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);

    assertThat(hunter.target()).isNotNull();
  }

  private AgilityMob hunter(double x) {
    AgilityMob mob = AgilityMob.at(bench, "zombie", x, 0.5D);
    mob.setTarget(bench.player);
    return mob;
  }

  private void learn(int level) {
    bench.ability("agility", "stealth", AbilitySlot.SECOND, level);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
  }
}
