package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillKinetics;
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

class TitanDiggerTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillKinetics.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private TitanDigger learn(int level) {
    Ground.setUp(bench, "kinetics", AbilitySlot.SECOND, level, Map.of());
    return level > 0 ? bench.handler("excavation", "kinetics", AbilitySlot.SECOND, TitanDigger.class) : null;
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
  void inTitanFormADigTakesTheFaceAroundIt() {
    learn(1).getConfig().durabilityPerBlock = 0;
    bench.player.setAttributeBase(art.arcane.adapt.api.attribute.Attributes.SCALE, 2D);
    for (int x = -1; x <= 1; x++) {
      for (int y = 59; y <= 61; y++) {
        bench.world.set(x, y, 3, "dirt");
      }
    }

    Ground.dig(bench, 0, 60, 3, "dirt");

    int cleared = 0;
    for (int x = -1; x <= 1; x++) {
      for (int y = 59; y <= 61; y++) {
        cleared += bench.world.blockAt(x, y, 3).isAir() ? 1 : 0;
      }
    }
    assertThat(cleared).isEqualTo(6);
  }

  @Test
  void atNormalSizeOnlyTheBlockBreaks() {
    learn(3);
    bench.world.set(1, 60, 3, "dirt");

    Ground.dig(bench, 0, 60, 3, "dirt");

    assertThat(bench.world.blockAt(1, 60, 3).type()).isEqualTo(Id.minecraft("dirt"));
  }
}
