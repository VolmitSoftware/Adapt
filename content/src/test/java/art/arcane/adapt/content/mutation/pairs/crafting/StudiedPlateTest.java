package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Crafting leading Discovery, first ability: Studied Plate cuts hits from banked species while crafted armor is worn. */
class StudiedPlateTest {
  private static final Id ZOMBIE = Id.minecraft("zombie");
  private static final Id SKELETON = Id.minecraft("skeleton");
  private static final List<EquipmentSlot> SLOTS = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET);
  private static final List<String> PIECES = List.of("iron_helmet", "iron_chestplate", "iron_leggings", "iron_boots");

  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillDiscovery.class, "discovery");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void withoutABankTheHitLandsInFull() {
    learn(3);
    wear(4, true);

    assertThat(hit(zombie(), 20D).damage()).isEqualTo(20D);
  }

  @Test
  void aFullBankAtTheTopLevelWithFourPiecesCutsEight() {
    learn(3);
    bank(ZOMBIE);
    wear(4, true);
    List<AdaptEffectEvent> cues = craft.cues(CraftingPairCues.STUDIED_PLATE);

    assertThat(hit(zombie(), 20D).damage()).isCloseTo(12D, within(1.0E-6D));
    assertThat(cues).hasSize(1);
  }

  @Test
  void twoPiecesCutHalf() {
    learn(3);
    bank(ZOMBIE);
    wear(2, true);

    assertThat(hit(zombie(), 20D).damage()).isCloseTo(16D, within(1.0E-6D));
  }

  @Test
  void theFirstLevelCutsLess() {
    learn(1);
    bank(ZOMBIE);
    wear(4, true);

    assertThat(hit(zombie(), 20D).damage()).isCloseTo(16D, within(1.0E-6D));
  }

  @Test
  void theCutNeverTakesMoreThanSixtyPercent() {
    learn(3);
    bank(ZOMBIE);
    wear(4, true);

    assertThat(hit(zombie(), 5D).damage()).isCloseTo(2D, within(1.0E-6D));
  }

  @Test
  void anArrowFromABankedSkeletonIsCut() {
    learn(3);
    bank(SKELETON);
    wear(4, true);
    FakeLiving skeleton = new FakeLiving(SKELETON, new Loc(craft.bench.world, 0.5D, 61D, 8.5D));
    FakeProjectile arrow = new FakeProjectile(Id.minecraft("arrow"), new Loc(craft.bench.world, 0.5D, 62D, 1.5D));
    arrow.setShooter(skeleton);

    EntityDamageByEntityEvent shot = craft.bench.adapt.post(new EntityDamageByEntityEvent(craft.bench.player, arrow,
        arrow, DamageCause.PROJECTILE, Id.minecraft("arrow"), 10D, false, FinalDamage.IDENTITY));

    assertThat(shot.damage()).isCloseTo(4D, within(1.0E-6D));
  }

  @Test
  void anUnstudiedSpeciesHitsInFull() {
    learn(3);
    bank(ZOMBIE);
    wear(4, true);
    FakeLiving pillager = new FakeLiving(Id.minecraft("pillager"), new Loc(craft.bench.world, 0.5D, 61D, 2.5D));

    assertThat(hit(pillager, 10D).damage()).isEqualTo(10D);
  }

  @Test
  void aPlayerAttackerIsNeverCut() {
    learn(3);
    bank(Id.minecraft("player"));
    wear(4, true);
    FakePlayer rival = craft.bench.platform.player("Rival", 0.5D, 61D, 2.5D);

    assertThat(hit(rival, 10D).damage()).isEqualTo(10D);
  }

  @Test
  void armorWithoutYourMarkDoesNothing() {
    learn(3);
    bank(ZOMBIE);
    wear(4, false);

    assertThat(hit(zombie(), 20D).damage()).isEqualTo(20D);
  }

  @Test
  void theStatsAreTheMultiplierAndTheCap() {
    StudiedPlate plate = learn(1);
    StatLines stats = new StatLines();

    plate.addSignatureStats(1, stats);

    assertThat(stats.lines()).hasSize(2);
  }

  private StudiedPlate learn(int level) {
    StudiedPlate plate = craft.ability(AbilitySlot.FIRST, level, StudiedPlate.class);
    ExplorersLuck luck = craft.bench.upgrade("discovery", ExplorersLuck.class, 1);
    craft.bench.upgrade("discovery", ExplorersLuck.class, luck.getMaxLevel());
    return plate;
  }

  private void bank(Id species) {
    SpeciesNotes.record(PlayerApi.profile(craft.bench.profile), species, 4D, 1000D);
  }

  private void wear(int count, boolean marked) {
    for (int index = 0; index < count; index++) {
      ItemRef piece = FakeItem.tool(PIECES.get(index), 200);
      if (marked) {
        Forging.stamp(piece, craft.bench.player);
      }
      craft.bench.player.inventory().setArmor(SLOTS.get(index), piece);
    }
  }

  private FakeLiving zombie() {
    return new FakeLiving(ZOMBIE, new Loc(craft.bench.world, 0.5D, 61D, 2.5D));
  }

  private EntityDamageByEntityEvent hit(EntityRef attacker, double damage) {
    return craft.bench.adapt.post(new EntityDamageByEntityEvent(craft.bench.player, attacker, attacker,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }
}
