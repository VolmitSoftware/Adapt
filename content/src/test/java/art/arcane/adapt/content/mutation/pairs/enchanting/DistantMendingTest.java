package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Ranged, second ability: Distant Mending repairs the bow from long kills. */
class DistantMendingTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillRanged.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void aKillPastTwentyBlocksRepairsOneAndAHalfTimesAtTheFirstLevel() {
    bench.ability("enchanting", "ranged", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("enchanting", "ranged", AbilitySlot.SECOND, DistantMending.class)).isNotNull();
    bench.player.holding(bow());

    EntityDeathEvent death = kill(25D, 10);

    assertThat(bench.player.inventory().mainHand().damage()).isEqualTo(70);
    assertThat(death.droppedExp()).isZero();
  }

  @Test
  void theTopLevelRepairsTwiceFromTwelveBlocks() {
    bench.ability("enchanting", "ranged", AbilitySlot.SECOND, 3);
    bench.player.holding(bow());

    kill(13D, 10);

    assertThat(bench.player.inventory().mainHand().damage()).isEqualTo(60);
  }

  @Test
  void aCloseKillLeavesTheExperienceOnTheGround() {
    bench.ability("enchanting", "ranged", AbilitySlot.SECOND, 3);
    bench.player.holding(bow());

    EntityDeathEvent death = kill(5D, 10);

    assertThat(bench.player.inventory().mainHand().damage()).isEqualTo(100);
    assertThat(death.droppedExp()).isEqualTo(10);
  }

  private EntityDeathEvent kill(double distance, int experience) {
    TestMob victim = TestMob.spawn(bench.platform, "zombie", distance + 0.5D, 0D);
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(bench.world, distance, 62D, 0D, 0F, 0F)));
    arrow.setShooter(bench.player);
    return bench.adapt.post(new EntityDeathEvent(victim, bench.player, arrow, bench.player, DamageCause.PROJECTILE,
        new ArrayList<>(), experience));
  }

  private static FakeItem bow() {
    return FakeItem.tool("bow", 384).withDamage(100).enchant("mending", 1);
  }
}
