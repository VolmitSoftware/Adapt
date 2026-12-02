package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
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

class PackedSpoilTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillCrafting.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private PackedSpoil learn(int level) {
    Ground.setUp(bench, "crafting", AbilitySlot.FIRST, level, Map.of());
    return level > 0 ? bench.handler("excavation", "crafting", AbilitySlot.FIRST, PackedSpoil.class) : null;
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
  void fourSandDugComeOutAsOneSandstone() {
    learn(1);
    for (int x = 0; x < 4; x++) {
      Ground.dig(bench, x, 60, 3, "sand");
    }

    assertThat(found("sandstone")).isEqualTo(1);
    assertThat(found("sand")).isZero();
  }

  @Test
  void aPartialBatchComesBackWhenYouLeave() {
    learn(1);
    for (int x = 0; x < 3; x++) {
      Ground.dig(bench, x, 60, 3, "sand");
    }

    bench.adapt.post(new PlayerQuitEvent(bench.player));

    assertThat(found("sand")).isEqualTo(3);
  }

  @Test
  void withoutTheAbilitySandStaysSand() {
    learn(0);
    Ground.dig(bench, 0, 60, 3, "sand");

    assertThat(found("sand")).isEqualTo(1);
  }
}
