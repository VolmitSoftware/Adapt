package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.api.xp.CombatXp;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.mockito.MockedStatic;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Unarmed leading Excavation, third ability: Grave Brawler rolls grave loot again. */
class GraveBrawlerTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillExcavation.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(FlyInPort.class);
    moves.close();
    bench.close();
  }

  private GraveBrawler learn(int level) {
    bench.ability("unarmed", "excavation", AbilitySlot.THIRD, level);
    return bench.handler("unarmed", "excavation", AbilitySlot.THIRD, GraveBrawler.class);
  }

  private EntityDeathEvent killWithBones() {
    zombie.setDead(true);
    return bench.adapt.post(new EntityDeathEvent(zombie, bench.player, bench.player, bench.player,
        DamageCause.ENTITY_ATTACK, new ArrayList<>(List.of(FakeItem.of("bone"))), 0));
  }

  @Test
  void theTopLevelAlwaysRollsAGraveMobsLootAgain() {
    learn(3);
    try (MockedStatic<CombatXp> graves = mockStatic(CombatXp.class, CALLS_REAL_METHODS)) {
      graves.when(() -> CombatXp.isGraveMob(any())).thenReturn(true);

      assertThat(killWithBones().drops()).hasSize(2);
    }
  }

  @Test
  void aStackTheGraveMobPickedUpIsNeverCopied() {
    learn(3);
    FakeItem diamonds = new FakeItem(Id.minecraft("diamond"), 64);
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, diamonds);
    zombie.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, 2F);
    try (MockedStatic<CombatXp> graves = mockStatic(CombatXp.class, CALLS_REAL_METHODS)) {
      graves.when(() -> CombatXp.isGraveMob(any())).thenReturn(true);
      zombie.setDead(true);

      EntityDeathEvent death = bench.adapt.post(new EntityDeathEvent(zombie, bench.player, bench.player, bench.player,
          DamageCause.ENTITY_ATTACK, new ArrayList<>(List.of(FakeItem.of("bone"), diamonds.copy())), 0));

      assertThat(death.drops()).hasSize(3);
      assertThat(death.drops()).filteredOn((ItemRef drop) -> drop.type().equals(Id.minecraft("diamond"))).hasSize(1);
    }
  }

  @Test
  void anEarthenShovelDigOpensAGraveInsideTheMutation() {
    learn(1).getConfig().graveChance = 1D;
    bench.player.holding(FakeItem.tool("iron_shovel", 250));

    bench.platform.protection().attemptBreak(bench.player, bench.world.set(0, 60, 3, "dirt").blockAt(0, 60, 3));

    assertThat(bench.world.entities()).filteredOn((EntityRef entity) -> CombatXp.isGraveMob(entity)).hasSize(1);
  }

  @Test
  void theFirstLevelRollsLessOften() {
    GraveBrawler brawler = learn(1);

    assertThat(brawler.getConfig().chanceByLevel[0]).isLessThan(brawler.getConfig().chanceByLevel[2]);
  }

  @Test
  void anOrdinaryMobKeepsItsLoot() {
    learn(3);

    assertThat(killWithBones().drops()).hasSize(1);
  }

  @Test
  void theSecondRollBurstsOutOfTheGroundAsSpritesWhereTheyAreDrawn() {
    learn(3);
    List<Loc> landings = new ArrayList<>();
    AdaptPorts.install(FlyInPort.class, new FlyInPort() {
      @Override
      public boolean fly(ItemRef item, Loc from, Loc to, FlyInSpec spec) {
        landings.add(to);
        return from.y() < to.y();
      }
    });
    try (MockedStatic<CombatXp> graves = mockStatic(CombatXp.class, CALLS_REAL_METHODS)) {
      graves.when(() -> CombatXp.isGraveMob(any())).thenReturn(true);

      assertThat(killWithBones().drops()).hasSize(1);
      assertThat(landings).hasSize(1);
    }
  }
}
