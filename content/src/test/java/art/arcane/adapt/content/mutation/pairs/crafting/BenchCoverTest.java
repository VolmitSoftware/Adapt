package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Blocking, third ability: Bench Cover blocks frontal hits while a Portable Table is open. */
class BenchCoverTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillBlocking.class, "blocking");
    craft.bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aFrontHitIsTakenByTheShieldWhileCrafting() {
    craft.ability(AbilitySlot.THIRD, 1, BenchCover.class);
    PortableBench.open(craft);

    assertThat(hitFrom(2.5D).isCancelled()).isTrue();
    assertThat(craft.bench.player.inventory().offHand().damage()).isEqualTo(2);
  }

  @Test
  void aTableOpenedOnADeniedBlockStillCovers() {
    craft.ability(AbilitySlot.THIRD, 1, BenchCover.class);
    PortableBench.openOnDeniedBlock(craft);

    assertThat(hitFrom(2.5D).isCancelled()).isTrue();
  }

  @Test
  void aHitFromBehindStillLands() {
    craft.ability(AbilitySlot.THIRD, 3, BenchCover.class);
    PortableBench.open(craft);

    assertThat(hitFrom(-2.5D).isCancelled()).isFalse();
  }

  @Test
  void closingTheTableDropsTheCover() {
    craft.ability(AbilitySlot.THIRD, 3, BenchCover.class);
    PortableBench.open(craft);
    PortableBench.close(craft);

    assertThat(hitFrom(2.5D).isCancelled()).isFalse();
  }

  @Test
  void aRefusedTableGivesNoCover() {
    craft.ability(AbilitySlot.THIRD, 3, BenchCover.class);
    PortableBench.refused(craft);

    assertThat(craft.bench.player.openStation()).isNull();
    assertThat(hitFrom(2.5D).isCancelled()).isFalse();
  }

  private EntityDamageByEntityEvent hitFrom(double z) {
    FakeLiving zombie = MutationKit.zombie(craft.bench.world, 0.5D, 61D, z);
    return craft.bench.adapt.post(new EntityDamageByEntityEvent(craft.bench.player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 3D, false, FinalDamage.IDENTITY));
  }
}
