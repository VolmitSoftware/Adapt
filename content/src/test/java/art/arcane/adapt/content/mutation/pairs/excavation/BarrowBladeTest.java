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

class BarrowBladeTest {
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

  private BarrowBlade learn(int level) {
    Ground.setUp(bench, "swords", AbilitySlot.FIRST, level, Map.of());
    return level > 0 ? bench.handler("excavation", "swords", AbilitySlot.FIRST, BarrowBlade.class) : null;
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
  void anEarthenDigCanOpenAGraveMarkedAsYours() {
    learn(1).getConfig().graveChance = 1D;

    Ground.dig(bench, 0, 60, 3, "dirt");

    List<EntityRef> dead = new ArrayList<>(spawned("zombie"));
    dead.addAll(spawned("skeleton"));
    assertThat(dead).hasSize(1);
    assertThat(Graves.digger(dead.get(0))).isEqualTo(bench.player.uuid());
  }

  @Test
  void aSwordKillOnAGraveMobSharpensTheSword() {
    learn(1).getConfig().rollChanceByLevel[0] = 0D;
    FakeLiving grave = MutationKit.zombie(bench.world, 1.5D, 61D, 0.5D);
    Graves.mark(grave, bench.player);
    bench.player.holding(FakeItem.tool("iron_sword", 250));

    death(grave, bench.player, bench.player);
    FakeLiving next = MutationKit.zombie(bench.world, 2.5D, 61D, 0.5D);

    assertThat(bench.kit.hit(bench.player, next, 4D, false).damage()).isEqualTo(5D);
  }

  @Test
  void anOrdinaryKillLeavesTheSwordAlone() {
    learn(3);
    FakeLiving plain = MutationKit.zombie(bench.world, 1.5D, 61D, 0.5D);
    bench.player.holding(FakeItem.tool("iron_sword", 250));

    death(plain, bench.player, bench.player);

    assertThat(bench.kit.hit(bench.player, MutationKit.zombie(bench.world, 2.5D, 61D, 0.5D), 4D, false).damage())
        .isEqualTo(4D);
  }
}
