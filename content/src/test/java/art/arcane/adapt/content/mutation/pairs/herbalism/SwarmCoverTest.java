package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Stealth, first ability: Swarm Cover sends your bees to blind a mob that targets you. */
class SwarmCoverTest {
  private static final Id BLINDNESS = Id.minecraft("blindness");
  private static final Id BEE = Id.minecraft("bee");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillStealth.class));
    bench.player.holding(new FakeItem(Id.minecraft("dandelion"), 1));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBeeSwarmsAndBlindsTheMob() {
    bench.ability("herbalism", "stealth", AbilitySlot.FIRST, 1);
    HerbalismG1Mob bee = HerbalismG1Mob.animal(bench.platform, BEE, 2.5D, 0.5D);
    HerbalismG1Mob zombie = HerbalismG1Mob.monster(bench.platform, Id.minecraft("zombie"), 6.5D, 0.5D);

    EntityTargetEvent target = aggro(zombie);

    assertThat(target.isCancelled()).isTrue();
    assertThat(zombie.effect(BLINDNESS).durationTicks()).isEqualTo(20);
    assertThat(bee.velocity().x()).as("pushed toward the mob at x 6.5").isPositive();
  }

  @Test
  void theTopLevelSendsThreeBeesForThreeSeconds() {
    bench.ability("herbalism", "stealth", AbilitySlot.FIRST, 3);
    List<HerbalismG1Mob> bees = List.of(HerbalismG1Mob.animal(bench.platform, BEE, 2.5D, 0.5D),
        HerbalismG1Mob.animal(bench.platform, BEE, 1.5D, 1.5D), HerbalismG1Mob.animal(bench.platform, BEE, 0.5D, 2.5D),
        HerbalismG1Mob.animal(bench.platform, BEE, -1.5D, 0.5D));
    HerbalismG1Mob zombie = HerbalismG1Mob.monster(bench.platform, Id.minecraft("zombie"), 6.5D, 0.5D);

    aggro(zombie);

    assertThat(zombie.effect(BLINDNESS).durationTicks()).isEqualTo(60);
    assertThat(bees.stream().filter((HerbalismG1Mob bee) -> bee.velocity().lengthSquared() > 0D).count()).isEqualTo(3L);
  }

  @Test
  void itNeedsOnlyAFlowerAndBees() {
    bench.ability("herbalism", "stealth", AbilitySlot.FIRST, 1);

    assertThat(bench.handler("herbalism", "stealth", AbilitySlot.FIRST, SwarmCover.class).getRequired()).isEmpty();
  }

  @Test
  void withoutBeesTheMobKeepsItsTarget() {
    bench.ability("herbalism", "stealth", AbilitySlot.FIRST, 3);
    HerbalismG1Mob zombie = HerbalismG1Mob.monster(bench.platform, Id.minecraft("zombie"), 6.5D, 0.5D);

    assertThat(aggro(zombie).isCancelled()).isFalse();
  }

  private EntityTargetEvent aggro(HerbalismG1Mob mob) {
    return bench.adapt.post(new EntityTargetEvent(mob, bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER));
  }
}
