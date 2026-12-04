package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillArchitect;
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

class ChalkedPathTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillArchitect.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private ChalkedPath learn(int level) {
    Ground.setUp(bench, "architect", AbilitySlot.THIRD, level, Map.of());
    bench.upgrade("architect", MasterBuilder.class, 1);
    return level > 0 ? bench.handler("excavation", "architect", AbilitySlot.THIRD, ChalkedPath.class) : null;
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
  void rightClickingAChalkGuideWithAShovelPressesItIntoPath() {
    learn(1);
    List<art.arcane.adapt.content.item.ChalkWandItem.Point> points = new ArrayList<>();
    for (int x = 0; x < 4; x++) {
      bench.world.set(x, 60, 3, "grass_block");
      points.add(new art.arcane.adapt.content.item.ChalkWandItem.Point(x, 61, 3));
    }
    try (org.mockito.MockedStatic<art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine> chalk =
             org.mockito.Mockito.mockStatic(art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine.class,
                 org.mockito.Mockito.CALLS_REAL_METHODS);
         org.mockito.MockedStatic<art.arcane.adapt.content.adaptation.architect.ArchitectChalkFill> fill =
             org.mockito.Mockito.mockStatic(art.arcane.adapt.content.adaptation.architect.ArchitectChalkFill.class)) {
      chalk.when(() -> art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine.plannedWand(bench.player))
          .thenReturn(org.mockito.Mockito.mock(art.arcane.adapt.content.item.ChalkWandItem.WandData.class));
      fill.when(() -> art.arcane.adapt.content.adaptation.architect.ArchitectChalkFill.path(
          org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
          org.mockito.ArgumentMatchers.anyDouble())).thenReturn(points);

      click(bench.world.blockAt(1, 60, 3));
      click(bench.world.blockAt(1, 60, 9));
    }

    for (int x = 0; x < 4; x++) {
      assertThat(bench.world.blockAt(x, 60, 3).type()).isEqualTo(Id.minecraft("dirt_path"));
    }
  }

  @Test
  void withoutAGuideAShovelClickPressesNothing() {
    learn(3);
    bench.world.set(1, 60, 3, "grass_block");

    click(bench.world.blockAt(1, 60, 3));

    assertThat(bench.world.blockAt(1, 60, 3).type()).isEqualTo(Id.minecraft("grass_block"));
  }

  private void click(art.arcane.adapt.platform.world.BlockRef block) {
    bench.adapt.post(new art.arcane.adapt.platform.event.player.PlayerInteractEvent(bench.player, art.arcane.adapt.platform.event.player.InteractAction.RIGHT_CLICK_BLOCK,
        art.arcane.adapt.platform.entity.Hand.MAIN_HAND, bench.player.inventory().mainHand(), block,
        art.arcane.adapt.platform.value.BlockFace.UP, null, art.arcane.adapt.platform.event.player.UseResult.DEFAULT, art.arcane.adapt.platform.event.player.UseResult.DEFAULT));
  }

  @Test
  void itNamesChalkLineAsItsRequirement() {
    assertThat(learn(1).getRequired()).containsExactly(ArchitectChalkLine.ID);
  }
}
