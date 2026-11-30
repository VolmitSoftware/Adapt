package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Trag'Oul, first ability: Reaping Cyclone raises the slain of the crimson slash. */
class ReapingCycloneTest {
  private static final Id SKELETON = Id.minecraft("skeleton");

  @TempDir
  Path data;

  private LungeBench swords;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    swords = new LungeBench(data, List.of(SkillSwords.class, SkillTragOul.class));
    swords.floor(4);
    zombie = MutationKit.zombie(swords.bench.world, 0.5D, 61D, 2.5D);
    zombie.setHealth(200D);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aCreatureSlainAfterTheSlashRisesAsAServant() {
    swords.bench.ability("swords", "tragoul", AbilitySlot.FIRST, 1);
    assertThat(swords.bench.handler("swords", "tragoul", AbilitySlot.FIRST, ReapingCyclone.class)).isNotNull();
    swords.fillFlow(zombie);
    swords.crit(zombie);

    swords.kill(zombie);

    assertThat(skeletons()).isEqualTo(1);
  }

  @Test
  void aNeighbourInTheSlashRisesToo() {
    swords.bench.ability("swords", "tragoul", AbilitySlot.FIRST, 3);
    FakeLiving neighbour = MutationKit.zombie(swords.bench.world, 1.5D, 61D, 3.5D);
    swords.fillFlow(zombie);
    swords.crit(zombie);

    swords.kill(neighbour);

    assertThat(skeletons()).isEqualTo(1);
  }

  @Test
  void aKillWithoutTheSlashRaisesNothing() {
    swords.bench.ability("swords", "tragoul", AbilitySlot.FIRST, 3);
    swords.bench.kit.hit(swords.bench.player, zombie, 4D, true);

    swords.kill(zombie);

    assertThat(skeletons()).isZero();
  }

  private long skeletons() {
    return swords.bench.world.entities().stream().filter((EntityRef entity) -> SKELETON.equals(entity.type())).count();
  }
}
