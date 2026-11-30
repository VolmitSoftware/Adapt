package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Hunter, second ability: Trophy Edge makes a focused sword kill count as clean. */
class TrophyEdgeTest {
  private static final Id ROTTEN_FLESH = Id.minecraft("rotten_flesh");

  @TempDir
  Path data;

  private SignatureBench bench;
  private DuelMob prey;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillHunter.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aFocusedSwordKillDropsATrophyWithoutSneakingAtTheTopLevel() throws ReflectiveOperationException {
    bench.ability("swords", "hunter", AbilitySlot.SECOND, 3);
    assertThat(bench.handler("swords", "hunter", AbilitySlot.SECOND, TrophyEdge.class)).isNotNull();
    hunt(3);

    assertThat(kill()).isPositive();
  }

  @Test
  void theFirstLevelNeedsMoreFocus() throws ReflectiveOperationException {
    bench.ability("swords", "hunter", AbilitySlot.SECOND, 1);
    hunt(3);

    assertThat(kill()).isZero();
  }

  @Test
  void withoutTheAbilityAnUnsneakingKillIsNotClean() throws ReflectiveOperationException {
    bench.kit.mutate("swords", "hunter");
    hunt(5);

    assertThat(kill()).isZero();
  }

  private void hunt(int hits) throws ReflectiveOperationException {
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    bench.upgrade("hunter", ApexPredator.class, 1);
    StalkersTrail trail = bench.upgrade("hunter", StalkersTrail.class, 1);
    Field chance = StalkersTrail.Config.class.getDeclaredField("trophyChanceBase");
    chance.setAccessible(true);
    chance.setDouble(trail.getConfig(), 1D);
    prey = DuelMob.monster(bench.world, 2.5D, 0.5D);
    bench.platform.host().track(prey);
    for (int i = 0; i < hits; i++) {
      bench.kit.hit(bench.player, prey, 2D, false);
    }
  }

  /** Rotten flesh the kill gave: in its drops, the inventory or on the ground. */
  private int kill() {
    prey.setHealth(0D);
    EntityDeathEvent death = bench.adapt.post(new EntityDeathEvent(prey, bench.player, bench.player, bench.player,
        DamageCause.ENTITY_ATTACK, new ArrayList<>(), 0));
    bench.advance(1);
    return bench.count(ROTTEN_FLESH) + (int) death.drops().stream().filter((ItemRef drop) -> ROTTEN_FLESH.equals(drop.type()))
        .mapToInt(ItemRef::amount).sum();
  }
}
