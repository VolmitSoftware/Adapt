package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillUnarmed;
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

class MoleHandsTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillUnarmed.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private MoleHands learn(int level) {
    Ground.setUp(bench, "unarmed", AbilitySlot.FIRST, level, Map.of());
    return level > 0 ? bench.handler("excavation", "unarmed", AbilitySlot.FIRST, MoleHands.class) : null;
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
  void bareHandsDigSoftGroundNearShovelSpeed() {
    learn(1);
    bench.player.holding(FakeItem.empty());

    bench.adapt.post(new art.arcane.adapt.platform.event.block.BlockDamageEvent(bench.player, bench.world.set(0, 60, 3, "dirt").blockAt(0, 60, 3),
        bench.player.inventory().mainHand(), false));

    assertThat(bench.player.modifier(art.arcane.adapt.api.attribute.Attributes.BLOCK_BREAK_SPEED,
        Id.adapt("excavation-mole-hands")).amount()).isCloseTo(2.6D, within(1.0E-9D));
  }

  @Test
  void theTopLevelSendsTheDropsIntoTheInventory() {
    learn(3);
    bench.player.holding(FakeItem.empty());

    Ground.dig(bench, 0, 60, 3, "dirt");

    assertThat(bench.world.items()).isEmpty();
    assertThat(found("dirt")).isEqualTo(1);
  }
}
