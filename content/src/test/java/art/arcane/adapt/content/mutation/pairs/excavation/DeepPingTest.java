package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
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

class DeepPingTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillPickaxes.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private DeepPing learn(int level) {
    Ground.setUp(bench, "pickaxe", AbilitySlot.SECOND, level, Map.of());
    return level > 0 ? bench.handler("excavation", "pickaxe", AbilitySlot.SECOND, DeepPing.class) : null;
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
  void aShovelDigNearOrePingsIt() {
    learn(1);
    bench.world.set(2, 58, 3, "iron_ore");

    Ground.dig(bench, 0, 60, 3, "dirt");

    assertThat(cued()).isTrue();
  }

  @Test
  void everyOreGlowsForAPlayerWithoutTheMod() {
    bench.world.spawnDisplays();
    learn(1);
    bench.world.set(2, 58, 3, "iron_ore");
    bench.world.set(-2, 59, 4, "diamond_ore");

    Ground.dig(bench, 0, 60, 3, "dirt");
    bench.advance(20);

    assertThat(bench.glowingBlocks()).containsExactlyInAnyOrder(new Vec3(2D, 58D, 3D), new Vec3(-2D, 59D, 4D));
    bench.advance(80);
    assertThat(bench.glowingBlocks()).isEmpty();
  }

  @Test
  void withNoOreAroundThePingIsSilent() {
    learn(3);

    Ground.dig(bench, 0, 60, 3, "dirt");

    assertThat(cued()).isFalse();
  }

  private boolean cued() {
    for (Id sound : List.of(Id.minecraft("block.rooted_dirt.break"), Id.minecraft("item.shovel.flatten"),
        Id.minecraft("block.gravel.break"), Id.minecraft("block.gravel.step"))) {
      if (bench.player.heardSounds().contains(sound)) {
        return true;
      }
    }
    return false;
  }
}
