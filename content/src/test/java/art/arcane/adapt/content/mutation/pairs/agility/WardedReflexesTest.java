package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillEnchanting;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Enchanting, third ability: Warded Reflexes pays experience for warded dodges. */
class WardedReflexesTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillEnchanting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aDodgeInWardedGearDropsExperience() {
    learn(1);
    ward();
    noWardSidestep();
    AgilityParents.catReflexesAlwaysDodge(bench);
    bench.player.setSprinting(true);

    AgilityParents.shot(bench, AgilityMob.at(bench, "skeleton", 0.5D, 8.5D));

    assertThat(bench.world.experience()).containsExactly(1);
  }

  @Test
  void aDodgeWithoutTheWardPaysNothing() {
    learn(3);
    AgilityParents.catReflexesAlwaysDodge(bench);
    bench.player.setSprinting(true);

    AgilityParents.shot(bench, AgilityMob.at(bench, "skeleton", 0.5D, 8.5D));

    assertThat(bench.world.experience()).isEmpty();
  }

  @Test
  void aShotAnotherPluginCancelsIsNoDodge() {
    learn(1);
    ward();
    noWardSidestep();
    AgilityParents.untouchableDodgeChance(bench, 0D);
    bench.adapt.bus().register(bench, EntityDamageByEntityEvent.class, EventPriority.NORMAL,
        (EntityDamageByEntityEvent e) -> e.setCancelled(true));
    bench.player.setSprinting(true);

    AgilityParents.shot(bench, AgilityMob.at(bench, "skeleton", 0.5D, 8.5D));

    assertThat(bench.world.experience()).isEmpty();
  }

  /** Zeroes the ward's own sidestep chance so only Untouchable's forced sidestep decides the shot. */
  private void noWardSidestep() {
    WardedReflexes reflexes = bench.handler("agility", "enchanting", AbilitySlot.THIRD, WardedReflexes.class);
    reflexes.getConfig().chancePerLevelByLevel = new double[] {0D, 0D, 0D};
  }

  private void ward() {
    FakeItem leggings = FakeItem.of("iron_leggings");
    leggings.setEnchantment(Id.minecraft("projectile_protection"), 4);
    bench.player.inventory().setArmor(EquipmentSlot.LEGS, leggings);
  }

  private void learn(int level) {
    bench.ability("agility", "enchanting", AbilitySlot.THIRD, level);
    AgilityParents.learn(bench, "agility", Untouchable.class, 1);
  }
}
