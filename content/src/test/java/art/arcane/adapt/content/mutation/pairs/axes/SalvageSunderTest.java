package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Crafting, first ability: Salvage Sunder plates the player per Sunder stack and strips geared mobs at the cap. */
class SalvageSunderTest {
  private static final Id CHESTPLATE = Id.minecraft("iron_chestplate");
  private static final Id SWORD = Id.minecraft("iron_sword");
  private static final Id PLATE = Id.of("adapt", "axes-salvage-sunder");

  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillCrafting.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
    zombie.setEquipment(EquipmentSlot.CHEST, FakeItem.of("iron_chestplate"));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void eachStackLandedPlatesThePlayerInArmorAndHalfThatToughness() {
    ability(1);

    hit(zombie, 2);

    int stacks = AxesKit.sunderStacks(axes.bench.player, zombie);
    assertThat(stacks).isPositive();
    assertThat(axes.bench.player.modifier(Attributes.ARMOR, PLATE).amount()).isEqualTo(0.5D * stacks);
    assertThat(axes.bench.player.modifier(Attributes.ARMOR_TOUGHNESS, PLATE).amount()).isEqualTo(0.25D * stacks);
  }

  @Test
  void theArmorStopsAtTheCap() {
    ability(1);
    handler().getConfig().armorCapByLevel = new double[]{1D, 1D, 1D};

    hit(zombie, 6);

    assertThat(axes.bench.player.modifier(Attributes.ARMOR, PLATE).amount()).isEqualTo(1D);
  }

  @Test
  void aHigherLevelPlatesMoreArmorPerStack() {
    ability(3);

    hit(zombie, 1);

    int stacks = AxesKit.sunderStacks(axes.bench.player, zombie);
    assertThat(axes.bench.player.modifier(Attributes.ARMOR, PLATE).amount()).isEqualTo(1D * stacks);
  }

  @Test
  void theArmorFadesSixSecondsAfterTheLastStackAndShreddingRefreshesIt() {
    ability(1);
    hit(zombie, 1);

    axes.bench.advance(100);
    assertThat(axes.bench.player.modifier(Attributes.ARMOR, PLATE)).isNotNull();
    hit(zombie, 1);
    axes.bench.advance(100);
    assertThat(axes.bench.player.modifier(Attributes.ARMOR, PLATE)).isNotNull();

    axes.bench.advance(25);
    assertThat(axes.bench.player.modifier(Attributes.ARMOR, PLATE)).isNull();
    assertThat(axes.bench.player.modifier(Attributes.ARMOR_TOUGHNESS, PLATE)).isNull();
  }

  @Test
  void deathAndLeavingTakeTheArmorOff() {
    ability(1);
    hit(zombie, 1);
    axes.bench.adapt.post(new EntityDeathEvent(axes.bench.player, null, null, null, DamageCause.ENTITY_ATTACK, List.of(), 0));
    assertThat(axes.bench.player.modifier(Attributes.ARMOR, PLATE)).isNull();

    hit(zombie, 1);
    assertThat(axes.bench.player.modifier(Attributes.ARMOR, PLATE)).isNotNull();
    axes.bench.adapt.post(new PlayerQuitEvent(axes.bench.player));

    assertThat(axes.bench.player.modifier(Attributes.ARMOR, PLATE)).isNull();
  }

  @Test
  void aHitAtTheSunderCapKnocksAPieceIntoTheInventory() {
    ability(1);
    sure();

    hit(zombie, AxesKit.sunderCap(axes.bench.player) + 1);

    assertThat(zombie.equipment(EquipmentSlot.CHEST).isEmpty()).isTrue();
    assertThat(carried(CHESTPLATE)).isEqualTo(1);
    assertThat(axes.bench.world.items()).isEmpty();
  }

  @Test
  void theHeldWeaponCanComeOffToo() {
    ability(1);
    sure();
    zombie.setEquipment(EquipmentSlot.CHEST, FakeItem.empty());
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.of("iron_sword"));

    hit(zombie, AxesKit.sunderCap(axes.bench.player) + 1);

    assertThat(zombie.equipment(EquipmentSlot.MAIN_HAND).isEmpty()).isTrue();
    assertThat(carried(SWORD)).isEqualTo(1);
  }

  @Test
  void hitsBelowTheCapLeaveTheGearOn() {
    ability(3);
    sure();

    hit(zombie, AxesKit.sunderCap(axes.bench.player));

    assertThat(zombie.equipment(EquipmentSlot.CHEST).type()).isEqualTo(CHESTPLATE);
  }

  @Test
  void playersNeverLoseArmor() {
    ability(1);
    sure();
    FakePlayer rival = axes.bench.world.add(new FakePlayer("Rival", new Loc(axes.bench.world, 0.5D, 61D, 2.5D)));
    axes.bench.platform.host().track(rival);
    rival.setEquipment(EquipmentSlot.CHEST, FakeItem.of("iron_chestplate"));

    for (int i = 0; i < 12; i++) {
      axes.bench.kit.hit(axes.bench.player, rival, 1D, false);
    }

    assertThat(rival.equipment(EquipmentSlot.CHEST).type()).isEqualTo(CHESTPLATE);
    assertThat(carried(CHESTPLATE)).isZero();
  }

  @Test
  void farmedMobsGiveNoSalvage() {
    ability(1);
    sure();
    MobOrigin.record(zombie, CreatureSpawnEvent.Reason.SPAWNER);

    hit(zombie, AxesKit.sunderCap(axes.bench.player) + 2);

    assertThat(zombie.equipment(EquipmentSlot.CHEST).type()).isEqualTo(CHESTPLATE);
    assertThat(carried(CHESTPLATE)).isZero();
  }

  @Test
  void withoutTheAbilityNothingIsPlatedOrStripped() {
    axes.bench.kit.mutate("axes", "crafting");
    axes.bench.upgrade("axes", SunderingCleave.class, 1);

    hit(zombie, 6);

    assertThat(zombie.equipment(EquipmentSlot.CHEST).type()).isEqualTo(CHESTPLATE);
    assertThat(axes.bench.player.modifier(Attributes.ARMOR, PLATE)).isNull();
  }

  @Test
  void aLandedStackPlaysThePlatingCue() {
    ability(1);
    List<AdaptEffectEvent> plating = axes.cues(AxesDeclarations.CUE_SALVAGE_PLATE);

    hit(zombie, 1);

    assertThat(plating).isNotEmpty();
    assertThat(plating.get(0).args().number("armor", 0D)).isEqualTo(0.5D * AxesKit.sunderStacks(axes.bench.player, zombie));
  }

  @Test
  void aKnockedPieceFliesInWithItsOwnCue() {
    ability(1);
    sure();
    List<AdaptEffectEvent> pops = axes.cues(AxesDeclarations.CUE_SALVAGE_POP);

    hit(zombie, AxesKit.sunderCap(axes.bench.player) + 1);

    assertThat(pops).isNotEmpty();
  }

  private void ability(int level) {
    axes.bench.ability("axes", "crafting", AbilitySlot.FIRST, level);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
  }

  private SalvageSunder handler() {
    return axes.bench.handler("axes", "crafting", AbilitySlot.FIRST, SalvageSunder.class);
  }

  private void sure() {
    handler().getConfig().stripChanceByLevel = new double[]{1D, 1D, 1D};
  }

  private int carried(Id type) {
    int count = 0;
    for (ItemRef item : axes.bench.player.inventory().contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(type)) {
        count += item.amount();
      }
    }
    return count;
  }

  private void hit(FakeLiving target, int times) {
    for (int i = 0; i < times; i++) {
      axes.bench.kit.hit(axes.bench.player, target, 4D, false);
    }
  }
}
