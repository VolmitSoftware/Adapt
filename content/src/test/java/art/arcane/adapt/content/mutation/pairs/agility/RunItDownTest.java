package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillHunter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Hunter, first ability: Run It Down holds top speed on a wounded quarry. */
class RunItDownTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillHunter.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void sprintingAtAWoundedMobHoldsTopSpeed() {
    learn(1);
    AgilityMob deer = AgilityMob.at(bench, "zombie", 0.5D, 8.5D);
    bench.kit.hit(bench.player, deer, 4D, false);
    deer.setHealth(10D);
    bench.player.setSprinting(true);

    AgilityParents.move(bench);

    assertThat(held()).isGreaterThan(0D);
  }

  @Test
  void sprintingAwayFromItHoldsNothing() {
    learn(3);
    AgilityMob deer = AgilityMob.at(bench, "zombie", 0.5D, -8.5D);
    bench.kit.hit(bench.player, deer, 4D, false);
    deer.setHealth(10D);
    bench.player.setSprinting(true);

    AgilityParents.move(bench);

    assertThat(held()).isZero();
  }

  private double held() {
    RunItDown run = bench.handler("agility", "hunter", AbilitySlot.FIRST, RunItDown.class);
    art.arcane.adapt.platform.entity.AttributeMod mod = bench.player.modifier(Attributes.MOVEMENT_SPEED,
        AdaptAttributeService.get().modifierKey(run.getId().toString(), "run-it-down"));
    return mod == null ? 0D : mod.amount();
  }

  private void learn(int level) {
    bench.ability("agility", "hunter", AbilitySlot.FIRST, level);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
  }
}
