package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.Clicks;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Crafting leading Nether, second ability: Crafted Skulls Burn charges thrown crafted skulls. */
class CraftedSkullsBurnTest {
  private static final Id SKULL = Id.minecraft("wither_skeleton_skull");

  @TempDir
  Path data;

  private CraftingBench craft;
  private FakeLiving target;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillNether.class, "nether");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aChargedCraftedSkullHitsHarder() {
    CraftedSkullsBurn burn = craft.ability(AbilitySlot.SECOND, 1, CraftedSkullsBurn.class);
    burn.getConfig().chargedByLevel = new double[]{1D, 1D, 1D};

    assertThat(throwAndHit(craft.craft(CraftingBench.item("wither_skeleton_skull"), SKULL).currentItem()))
        .isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void aSkullThrownFromAClickPaperPostsOnADeniedBlockStillCharges() {
    CraftedSkullsBurn burn = craft.ability(AbilitySlot.SECOND, 1, CraftedSkullsBurn.class);
    burn.getConfig().chargedByLevel = new double[]{1D, 1D, 1D};
    craft.bench.player.holding(craft.craft(CraftingBench.item("wither_skeleton_skull"), SKULL).currentItem());
    craft.bench.adapt.post(Clicks.onDeniedBlock(craft.bench.player, Hand.MAIN_HAND, UseResult.DEFAULT));

    assertThat(launchAndHit()).isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void aFoundSkullFliesPlain() {
    CraftedSkullsBurn burn = craft.ability(AbilitySlot.SECOND, 3, CraftedSkullsBurn.class);
    burn.getConfig().chargedByLevel = new double[]{1D, 1D, 1D};

    assertThat(throwAndHit(CraftingBench.item("wither_skeleton_skull"))).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void aChargedHitWithersTheTarget() {
    CraftedSkullsBurn burn = craft.ability(AbilitySlot.SECOND, 3, CraftedSkullsBurn.class);
    burn.getConfig().chargedByLevel = new double[]{1D, 1D, 1D};
    throwAndHit(craft.craft(CraftingBench.item("wither_skeleton_skull"), SKULL).currentItem());

    assertThat(target.effect(Id.minecraft("wither"))).isNotNull();
  }

  private double throwAndHit(ItemRef skull) {
    craft.use(skull);
    return launchAndHit();
  }

  private double launchAndHit() {
    FakeProjectile thrown = new FakeProjectile(Id.minecraft("wither_skull"), new Loc(craft.bench.world, 0.5D, 62D, 1.5D));
    thrown.setShooter(craft.bench.player);
    craft.bench.adapt.post(new ProjectileLaunchEvent(thrown));
    target = MutationKit.zombie(craft.bench.world, 0.5D, 61D, 4D);
    return craft.bench.adapt.post(new EntityDamageByEntityEvent(target, thrown, craft.bench.player, DamageCause.PROJECTILE,
        Id.minecraft("wither_skull"), 4D, false, FinalDamage.IDENTITY)).damage();
  }
}
