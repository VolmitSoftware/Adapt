package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.value.ChunkPos;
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

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class BuriedCurseTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillEnchanting.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private BuriedCurse learn(int level) {
    Ground.setUp(bench, "enchanting", AbilitySlot.THIRD, level, Map.of());
    return level > 0 ? bench.handler("excavation", "enchanting", AbilitySlot.THIRD, BuriedCurse.class) : null;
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
  void aCursedItemBuriedInYourHoleComesBackCleansed() {
    learn(3);
    BlockRef hole = Ground.dig(bench, 0, 60, 3, "dirt");
    bench.world.items().forEach(art.arcane.adapt.testkit.FakeItemEntity::remove);
    FakeItem helmet = FakeItem.tool("iron_helmet", 165);
    helmet.setEnchantment(Id.minecraft("binding_curse"), 1);
    bench.world.dropItem(hole.center().position(), helmet);
    bench.world.set(0, 60, 3, "dirt");

    bench.adapt.post(new art.arcane.adapt.platform.event.block.BlockPlaceEvent(bench.player, hole, art.arcane.adapt.testkit.FakeBlockState.of("air"),
        hole.relative(art.arcane.adapt.platform.value.BlockFace.DOWN), FakeItem.of("dirt"),
        art.arcane.adapt.platform.entity.Hand.MAIN_HAND));
    boolean gone = found("iron_helmet") == 0;
    bench.advance(1300);

    assertThat(gone).isTrue();
    assertThat(found("iron_helmet")).isEqualTo(1);
    for (art.arcane.adapt.testkit.FakeItemEntity item : bench.world.items()) {
      if (item.isValid() && item.item().type().equals(Id.minecraft("iron_helmet"))) {
        assertThat(item.item().enchantmentLevel(Id.minecraft("binding_curse"))).isZero();
      }
    }
  }

  @Test
  void aBurialSurvivesALostRuntimeWithoutAnAnchor() throws ReflectiveOperationException {
    BuriedCurse curse = learn(3);
    BlockRef hole = Ground.dig(bench, 0, 60, 3, "dirt");
    bench.world.items().forEach(art.arcane.adapt.testkit.FakeItemEntity::remove);
    FakeItem helmet = FakeItem.tool("iron_helmet", 165);
    helmet.setEnchantment(Id.minecraft("binding_curse"), 1);
    bench.world.dropItem(hole.center().position(), helmet);
    bench.world.set(0, 60, 3, "dirt");
    bench.adapt.post(new art.arcane.adapt.platform.event.block.BlockPlaceEvent(bench.player, hole, art.arcane.adapt.testkit.FakeBlockState.of("air"),
        hole.relative(art.arcane.adapt.platform.value.BlockFace.DOWN), FakeItem.of("dirt"),
        art.arcane.adapt.platform.entity.Hand.MAIN_HAND));

    Field memory = BuriedCurse.class.getDeclaredField("buried");
    memory.setAccessible(true);
    ((Map<?, ?>) memory.get(curse)).clear();
    bench.adapt.post(new ChunkEvent(bench.world, new ChunkPos(0, 0), ChunkEvent.Phase.LOAD, false));
    bench.advance(1300);

    assertThat(found("iron_helmet")).isEqualTo(1);
  }

  @Test
  void theBurialKeyCarriesWhenItIsDue() {
    assertThat(BuriedCurse.due("3f2a@123456789")).isEqualTo(123456789L);
    assertThat(BuriedCurse.due("no-due")).isZero();
    assertThat(BuriedCurse.due("x@soon")).isZero();
  }
}
