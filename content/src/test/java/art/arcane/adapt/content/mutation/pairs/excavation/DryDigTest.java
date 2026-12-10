package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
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

class DryDigTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillSeaborne.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private DryDig learn(int level) {
    Ground.setUp(bench, "seaborne", AbilitySlot.FIRST, level, Map.of());
    return level > 0 ? bench.handler("excavation", "seaborne", AbilitySlot.FIRST, DryDig.class) : null;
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
  void waterCannotFlowIntoADryDig() {
    learn(1);
    bench.world.set(0, 61, 3, "water");

    BlockRef dug = Ground.dig(bench, 0, 60, 3, "sand");
    boolean held = flow(dug).isCancelled();
    bench.advance(210);

    assertThat(held).isTrue();
    assertThat(flow(dug).isCancelled()).isFalse();
  }

  @Test
  void aDryLandDigIsLeftToTheWater() {
    learn(3);

    BlockRef dug = Ground.dig(bench, 0, 60, 3, "sand");

    assertThat(flow(dug).isCancelled()).isFalse();
  }

  private art.arcane.adapt.platform.event.block.BlockFromToEvent flow(BlockRef into) {
    return bench.adapt.post(new art.arcane.adapt.platform.event.block.BlockFromToEvent(into.relative(art.arcane.adapt.platform.value.BlockFace.UP),
        into, art.arcane.adapt.platform.value.BlockFace.DOWN));
  }

  @Test
  void aDigInLandYouMayNotBreakHoldsNoWaterBack() {
    learn(1);
    bench.world.set(0, 61, 3, "water");
    BlockRef dug = bench.world.set(0, 60, 3, "sand").blockAt(0, 60, 3);
    bench.platform.protection().deny(true);

    bench.breakBlock(dug);
    dug.setType(Id.minecraft("air"), false);

    assertThat(flow(dug).isCancelled()).isFalse();
  }
}
