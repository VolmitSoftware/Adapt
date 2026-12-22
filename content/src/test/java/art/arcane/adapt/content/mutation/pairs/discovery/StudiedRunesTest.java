package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.RecordingFx;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Discovery leading Enchanting, third ability: Studied Runes retunes the weapon's damage enchantment to a studied species. */
class StudiedRunesTest {
  private static final Id ZOMBIE = Id.minecraft("zombie");
  private static final Id SPIDER = Id.minecraft("spider");
  private static final Id CREEPER = Id.minecraft("creeper");
  private static final Id DROWNED = Id.minecraft("drowned");
  private static final double BASE = 10D;
  private static final double TOLERANCE = 0.25D;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillEnchanting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("discovery", "enchanting", AbilitySlot.THIRD, level);
    assertThat(bench.handler("discovery", "enchanting", AbilitySlot.THIRD, StudiedRunes.class)).isNotNull();
    bench.upgrade("discovery", ExplorersLuck.class, 1);
  }

  private void study(Id species) {
    SpeciesNotes.record(PlayerApi.profile(bench.profile), species, 0.1D, 1000D);
  }

  private void wield(String enchantment, int level) {
    bench.player.holding(FakeItem.tool("netherite_sword", 2031).enchant(enchantment, level));
  }

  private FakeLiving mob(Id type, EntityTrait... traits) {
    FakeLiving mob = bench.world.add(new FakeLiving(type, new Loc(bench.world, 0.5D, SignatureBench.Y, 2.5D)));
    mob.trait(EntityTrait.MONSTER);
    for (EntityTrait trait : traits) {
      mob.trait(trait);
    }
    mob.setAttributeBase(Attributes.MAX_HEALTH, 100D);
    mob.setHealth(100D);
    bench.platform.host().track(mob);
    return mob;
  }

  private double hit(FakeLiving victim) {
    return bench.kit.hit(bench.player, victim, BASE, false).damage();
  }

  @Test
  void sharpnessFiveHitsAStudiedZombieAsSmiteFiveAtTheTopLevel() {
    learn(3);
    study(ZOMBIE);
    wield("sharpness", 5);

    assertThat(hit(mob(ZOMBIE, EntityTrait.UNDEAD))).isCloseTo(BASE + 12.5D - 3D, within(TOLERANCE));
  }

  @Test
  void anUnstudiedZombieTakesThePlainHit() {
    learn(3);
    wield("sharpness", 5);

    assertThat(hit(mob(ZOMBIE, EntityTrait.UNDEAD))).isCloseTo(BASE, within(TOLERANCE));
  }

  @Test
  void aStudiedSpiderTakesBaneOfArthropods() {
    learn(3);
    study(SPIDER);
    wield("sharpness", 5);

    assertThat(hit(mob(SPIDER, EntityTrait.SPIDER))).isCloseTo(BASE + 12.5D - 3D, within(TOLERANCE));
  }

  @Test
  void aStudiedDrownedTakesImpalingWhenItIsTheBestFit() {
    learn(3);
    study(DROWNED);
    wield("sharpness", 5);

    assertThat(hit(mob(DROWNED, EntityTrait.WATER_MOB))).isCloseTo(BASE + 12.5D - 3D, within(TOLERANCE));
  }

  @Test
  void aStudiedCreeperKeepsSharpness() {
    learn(3);
    study(CREEPER);
    wield("sharpness", 5);

    assertThat(hit(mob(CREEPER))).isCloseTo(BASE, within(TOLERANCE));
  }

  @Test
  void eachLevelCountsTheEnchantmentOneLevelHigher() {
    study(SPIDER);
    wield("sharpness", 5);
    learn(1);
    StudiedRunes runes = bench.handler("discovery", "enchanting", AbilitySlot.THIRD, StudiedRunes.class);
    FakeLiving spider = mob(SPIDER, EntityTrait.SPIDER);

    assertThat(hit(spider)).isCloseTo(BASE + 2.5D * 3 - 3D, within(TOLERANCE));
    bench.kit.learn("discovery", "enchanting", AbilitySlot.THIRD, 2);
    assertThat(hit(spider)).isCloseTo(BASE + 2.5D * 4 - 3D, within(TOLERANCE));
    assertThat(runes.offset(1)).isEqualTo(-2);
    assertThat(runes.offset(3)).isZero();
  }

  @Test
  void aWeaponAlreadyEnchantedForTheKindGainsNothing() {
    learn(3);
    study(ZOMBIE);
    wield("smite", 5);

    assertThat(hit(mob(ZOMBIE, EntityTrait.UNDEAD))).isCloseTo(BASE, within(TOLERANCE));
  }

  @Test
  void anAscendedLevelCounts() {
    learn(3);
    study(ZOMBIE);
    wield("sharpness", 6);

    assertThat(hit(mob(ZOMBIE, EntityTrait.UNDEAD))).isCloseTo(BASE + 15D - 3.5D, within(TOLERANCE));
  }

  @Test
  void aPlayerIsNeverAffectedEvenWhenItsKindIsBanked() {
    learn(3);
    study(Id.minecraft("player"));
    wield("sharpness", 5);
    FakePlayer rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2.5D);
    rival.trait(EntityTrait.UNDEAD);

    assertThat(bench.kit.hit(bench.player, rival, BASE, false).damage()).isCloseTo(BASE, within(TOLERANCE));
  }

  @Test
  void aThrownTridentCountsItsOwnEnchantments() {
    learn(3);
    study(ZOMBIE);
    FakeLiving zombie = mob(ZOMBIE, EntityTrait.UNDEAD);
    FakeProjectile trident = new FakeProjectile(Id.minecraft("trident"), new Loc(bench.world, 0.5D, SignatureBench.Y, 1.5D));
    trident.setItem(FakeItem.tool("trident", 250).enchant("sharpness", 5));
    trident.setShooter(bench.player);

    double damage = bench.adapt.post(new EntityDamageByEntityEvent(zombie, trident, bench.player, DamageCause.PROJECTILE,
        Id.minecraft("trident"), BASE, false, FinalDamage.IDENTITY)).damage();

    assertThat(damage).isCloseTo(BASE + 12.5D - 3D, within(TOLERANCE));
  }

  @Test
  void anUnarmedHitGainsNothing() {
    learn(3);
    study(ZOMBIE);
    bench.player.holding(FakeItem.empty());

    assertThat(hit(mob(ZOMBIE, EntityTrait.UNDEAD))).isCloseTo(BASE, within(TOLERANCE));
  }

  @Test
  void withoutTheAbilityLearnedNothingChanges() {
    learn(3);
    bench.kit.learn("discovery", "enchanting", AbilitySlot.THIRD, 0);
    study(ZOMBIE);
    wield("sharpness", 5);

    assertThat(hit(mob(ZOMBIE, EntityTrait.UNDEAD))).isCloseTo(BASE, within(TOLERANCE));
  }

  @Test
  void aHitThatBoostsShowsTheRuneCue() {
    learn(3);
    study(ZOMBIE);
    wield("sharpness", 5);
    bench.platform.fx().clear();

    hit(mob(ZOMBIE, EntityTrait.UNDEAD));
    bench.advance(2);

    assertThat(bench.platform.fx().particles()).anyMatch((RecordingFx.Particle p) -> p.spec().type().equals(Id.minecraft("enchant")));
  }

  @Test
  void theReadoutListsTheEnchantmentsOnACreaturesGear() {
    FakeLiving zombie = mob(ZOMBIE, EntityTrait.UNDEAD);
    zombie.setEquipment(EquipmentSlot.HEAD, FakeItem.tool("iron_helmet", 165).enchant("protection", 3));
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.tool("iron_sword", 250).enchant("sharpness", 2));

    assertThat(StudiedRunes.runes(zombie)).contains("Protection").contains("III").contains("Sharpness").contains("II");
    assertThat(StudiedRunes.rows(zombie)).hasSize(2);
  }
}
