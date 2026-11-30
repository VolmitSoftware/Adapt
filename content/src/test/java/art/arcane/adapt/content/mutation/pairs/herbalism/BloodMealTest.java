package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Hunter, third ability: Blood Meal grows the crops around a kill. */
class BloodMealTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillHunter.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aKillGrowsTheCropsInReach() {
    bench.ability("herbalism", "hunter", AbilitySlot.THIRD, 1);
    bench.upgrade("herbalism", Wildgrowth.class, 1);
    BlockRef near = HerbalismG1Fixtures.wheat(bench, 3, 61, 3, 2);
    BlockRef far = HerbalismG1Fixtures.wheat(bench, 7, 61, 3, 2);

    kill();

    assertThat(near.state().age()).isEqualTo(3);
    assertThat(far.state().age()).isEqualTo(2);
  }

  @Test
  void theTopLevelReachesFartherButWaitsBetweenKills() {
    bench.ability("herbalism", "hunter", AbilitySlot.THIRD, 3);
    bench.upgrade("herbalism", Wildgrowth.class, 1);
    BlockRef far = HerbalismG1Fixtures.wheat(bench, 7, 61, 3, 2);

    kill();
    kill();

    assertThat(far.state().age()).isEqualTo(3);
  }

  @Test
  void withoutWildgrowthAKillGrowsNothing() {
    bench.ability("herbalism", "hunter", AbilitySlot.THIRD, 3);
    BlockRef near = HerbalismG1Fixtures.wheat(bench, 3, 61, 3, 2);

    kill();

    assertThat(near.state().age()).isEqualTo(2);
  }

  private void kill() {
    HerbalismG1Mob zombie = HerbalismG1Mob.monster(bench.platform, Id.minecraft("zombie"), 1.5D, 1.5D);
    bench.adapt.post(new EntityDeathEvent(zombie, bench.player, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        List.of(), 0));
  }
}
