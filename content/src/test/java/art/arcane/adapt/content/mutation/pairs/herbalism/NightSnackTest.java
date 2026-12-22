package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Stealth, third ability: Night Snack hides you the moment you eat. */
class NightSnackTest {
  private static final Id INVISIBILITY = Id.minecraft("invisibility");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillStealth.class));
    bench.player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSneakingSnackHidesYouAndMobsLoseYou() {
    bench.ability("herbalism", "stealth", AbilitySlot.THIRD, 1);

    HerbalismG1Fixtures.eat(bench, "golden_carrot");

    assertThat(bench.player.effect(INVISIBILITY).durationTicks()).isEqualTo(100);
    HerbalismG1Mob zombie = HerbalismG1Mob.monster(bench.platform, Id.minecraft("zombie"), 4.5D, 0.5D);
    assertThat(bench.adapt.post(new EntityTargetEvent(zombie, bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER))
        .isCancelled()).isTrue();
  }

  @Test
  void theTopLevelHidesLongerButOnlyOnceACooldown() {
    bench.ability("herbalism", "stealth", AbilitySlot.THIRD, 3);

    HerbalismG1Fixtures.eat(bench, "glow_berries");
    assertThat(bench.player.effect(INVISIBILITY).durationTicks()).isEqualTo(240);
    bench.player.removeEffect(INVISIBILITY);
    HerbalismG1Fixtures.eat(bench, "glow_berries");

    assertThat(bench.player.hasEffect(INVISIBILITY)).isFalse();
  }

  @Test
  void standingUpOrOtherFoodHidesNothing() {
    bench.ability("herbalism", "stealth", AbilitySlot.THIRD, 3);
    HerbalismG1Fixtures.eat(bench, "bread");
    bench.player.setSneaking(false);
    HerbalismG1Fixtures.eat(bench, "golden_carrot");

    assertThat(bench.player.hasEffect(INVISIBILITY)).isFalse();
  }
}
