package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillSwords;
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

class MudCoatedEdgeTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillSwords.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private MudCoatedEdge learn(int level) {
    Ground.setUp(bench, "swords", AbilitySlot.THIRD, level, Map.of());
    return level > 0 ? bench.handler("excavation", "swords", AbilitySlot.THIRD, MudCoatedEdge.class) : null;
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
  void aMudDigCoatsTheSwordForThreeHits() {
    learn(1);
    Ground.dig(bench, 0, 60, 3, "mud");
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    List<FakeLiving> targets = new ArrayList<>();
    for (int i = 0; i < 4; i++) {
      FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D + i, 61D, 0.5D);
      bench.kit.hit(bench.player, zombie, 1D, false);
      targets.add(zombie);
    }

    for (int i = 0; i < 3; i++) {
      assertThat(targets.get(i).effect(Id.minecraft("poison")).durationTicks()).isEqualTo(40);
    }
    assertThat(targets.get(3).effect(Id.minecraft("poison"))).isNull();
  }

  @Test
  void dirtLeavesTheSwordClean() {
    learn(3);
    Ground.dig(bench, 0, 60, 3, "dirt");
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, 61D, 0.5D);

    bench.kit.hit(bench.player, zombie, 1D, false);

    assertThat(zombie.effect(Id.minecraft("poison"))).isNull();
  }
}
