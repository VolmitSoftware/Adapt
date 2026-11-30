package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class BoneDirtTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillTragOul.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private BoneDirt learn(int level) {
    Ground.setUp(bench, "tragoul", AbilitySlot.THIRD, level, Map.of());
    return level > 0 ? bench.handler("excavation", "tragoul", AbilitySlot.THIRD, BoneDirt.class) : null;
  }

  private int found(String type) {
    return bench.count(Id.minecraft(type));
  }

  private List<EntityRef> spawned(String type) {
    List<EntityRef> found = new ArrayList<>();
    for (EntityRef entity : bench.world.entities()) {
      if (entity.type().equals(Id.minecraft(type)) && entity.isValid()) {
        found.add(entity);
      }
    }
    return found;
  }

  private art.arcane.adapt.platform.event.entity.EntityDeathEvent death(FakeLiving victim, EntityRef by,
                                                                    art.arcane.adapt.platform.entity.PlayerRef killer) {
    return bench.adapt.post(new art.arcane.adapt.platform.event.entity.EntityDeathEvent(victim, killer, by, by,
        art.arcane.adapt.platform.event.entity.DamageCause.ENTITY_ATTACK, new ArrayList<>(), 0));
  }

  @Test
  void aDirtDigCanTurnUpBones() {
    learn(1).getConfig().chanceByLevel[0] = 1D;

    Ground.dig(bench, 0, 60, 3, "dirt");

    assertThat(found("bone")).isEqualTo(1);
  }

  @Test
  void theTopLevelTurnsUpTwo() {
    learn(3).getConfig().chanceByLevel[2] = 1D;

    Ground.dig(bench, 0, 60, 3, "soul_soil");

    assertThat(found("bone")).isEqualTo(2);
  }

  @Test
  void sandHoldsNoBones() {
    learn(3).getConfig().chanceByLevel[2] = 1D;

    Ground.dig(bench, 0, 60, 3, "sand");

    assertThat(found("bone")).isZero();
  }
}
