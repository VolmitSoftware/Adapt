package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareResultEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Discovery leading Crafting, third ability: Trim Lore turns armor trims into guards against their home's creatures. */
class TrimLoreTest {
  private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
  private static final String[] PIECES = {"iron_helmet", "iron_chestplate", "iron_leggings", "iron_boots"};

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillCrafting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void oneRibPieceCutsWitherSkeletonDamageByTheLevelRate() {
    learn(1);
    wear(1, "rib");
    List<AdaptEffectEvent> cues = DiscoveryBench.cues(bench, "trim_lore");

    assertThat(hit(mob("wither_skeleton"))).isCloseTo(9.4D, within(1.0E-6D));
    assertThat(cues).hasSize(1);
  }

  @Test
  void aHigherLevelCutsMorePerPiece() {
    learn(3);
    wear(1, "rib");

    assertThat(hit(mob("wither_skeleton"))).isCloseTo(8.8D, within(1.0E-6D));
  }

  @Test
  void fourPiecesStackToTheCap() {
    learn(3);
    wear(4, "rib");

    assertThat(hit(mob("blaze"))).isCloseTo(5.2D, within(1.0E-6D));
  }

  @Test
  void aZombieIsNotGuardedAgainstByRib() {
    learn(3);
    wear(4, "rib");

    assertThat(hit(mob("zombie"))).isEqualTo(10D);
  }

  @Test
  void playerDamageIsNeverCut() {
    learn(3);
    wear(4, "rib");
    FakePlayer foe = bench.platform.player("Foe", 0.5D, SignatureBench.Y, 3.5D);

    assertThat(hit(foe)).isEqualTo(10D);
  }

  @Test
  void aBossTakesHalfTheCut() {
    learn(3);
    wear(4, "rib");

    assertThat(hit(mob("wither"))).isCloseTo(7.6D, within(1.0E-6D));
  }

  @Test
  void aRibSetBlocksWitherAtTheTopLevelOnly() {
    learn(2);
    wear(4, "rib");
    assertThat(wither().isCancelled()).isFalse();

    bench.kit.learn("discovery", "crafting", AbilitySlot.THIRD, 3);
    assertThat(wither().isCancelled()).isTrue();
  }

  @Test
  void aSnoutSetKeepsPiglinsNeutral() {
    learn(3);
    wear(4, "snout");

    EntityTargetEvent target = bench.adapt.post(new EntityTargetEvent(mob("piglin"), bench.player,
        EntityTargetEvent.Reason.CLOSEST_PLAYER));

    assertThat(target.isCancelled()).isTrue();
  }

  @Test
  void trailRuinTrimsCountAQuarterToEveryHome() {
    learn(1);
    wear(1, "wayfinder");

    assertThat(hit(mob("husk"))).isCloseTo(9.85D, within(1.0E-6D));
  }

  @Test
  void takingOffAPieceDropsItsGuardAtOnce() {
    learn(1);
    wear(1, "rib");
    assertThat(hit(mob("wither_skeleton"))).isLessThan(10D);

    bench.player.setEquipment(EquipmentSlot.HEAD, FakeItem.empty());

    assertThat(hit(mob("wither_skeleton"))).isEqualTo(10D);
  }

  @Test
  void aSmithingTableTrimIsRecordedOnTheResult() {
    learn(1);
    ItemRef chestplate = FakeItem.tool("iron_chestplate", 240);

    PrepareResultEvent smith = bench.adapt.post(new PrepareResultEvent(bench.player, InventoryKind.SMITHING,
        List.of(FakeItem.of("rib_armor_trim_smithing_template"), chestplate, FakeItem.of("iron_ingot")), chestplate.copy()));

    assertThat(smith.result().data().get(TrimLore.TRIM)).isEqualTo("rib");
  }

  @Test
  void aPlayerWhoHasNotLearnedItIsNotGuarded() {
    bench.kit.mutate("discovery", "crafting");
    wear(4, "rib");

    assertThat(hit(mob("wither_skeleton"))).isEqualTo(10D);
  }

  private void learn(int level) {
    bench.ability("discovery", "crafting", AbilitySlot.THIRD, level);
  }

  private void wear(int pieces, String pattern) {
    for (int index = 0; index < pieces; index++) {
      ItemRef piece = FakeItem.tool(PIECES[index], 200);
      piece.data().set(TrimLore.TRIM, pattern);
      bench.player.setEquipment(ARMOR[index], piece);
    }
  }

  private DiscoveryMob mob(String type) {
    return bench.world.add(new DiscoveryMob(Id.minecraft(type), new Loc(bench.world, 0.5D, SignatureBench.Y, 3.5D)));
  }

  private double hit(EntityRef attacker) {
    EntityDamageByEntityEvent hit = bench.adapt.post(new EntityDamageByEntityEvent(bench.player, attacker, attacker,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 10D, false, FinalDamage.IDENTITY));
    return hit.damage();
  }

  private EntityPotionEffectEvent wither() {
    return bench.adapt.post(new EntityPotionEffectEvent(bench.player, Id.minecraft("wither"), null,
        EffectInstance.of(Id.minecraft("wither"), 200, 0), EntityPotionEffectEvent.Action.ADDED,
        EntityPotionEffectEvent.Cause.ATTACK));
  }
}
