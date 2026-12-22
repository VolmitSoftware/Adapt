package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.pairs.ExperiencePoints;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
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
import static org.assertj.core.api.Assertions.within;

/** Axes leading Enchanting, first ability: Arcane Edge burns experience for damage per enchantment level. */
class ArcaneEdgeTest {
  private static final double HIT = 6D;
  private static final Id MAGIC = Id.minecraft("magic");

  @TempDir
  Path data;

  private AxesBench axes;
  private SignatureBench bench;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillEnchanting.class));
    bench = axes.bench;
    bench.player.holding(loadedAxe());
    bench.player.setLevel(40);
    bench.player.setExpProgress(0F);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aHitSpendsThreePointsAndAddsMagicBonus() {
    bench.ability("axes", "enchanting", AbilitySlot.FIRST, 1);
    FakeLiving zombie = zombie(0.5D, 2.5D);
    List<AdaptEffectEvent> cues = axes.cues(AxesDeclarations.CUE_ARCANE_EDGE);
    int before = held();

    EntityDamageByEntityEvent hit = hit(zombie);

    assertThat(hit.damage()).isCloseTo(HIT, within(1.0E-9D));
    assertThat(zombie.damageTaken()).isCloseTo(3.4D, within(1.0E-9D));
    assertThat(zombie.lastDamageType()).isEqualTo(MAGIC);
    assertThat(before - held()).isEqualTo(3);
    assertThat(cues).hasSize(1);
  }

  @Test
  void theBonusPerLevelScales() {
    ArcaneEdge edge = learn(3);
    FakeLiving zombie = zombie(0.5D, 2.5D);

    hit(zombie);

    assertThat(zombie.damageTaken()).isCloseTo(6.8D, within(1.0E-9D));
    assertThat(edge.perLevel(1)).isEqualTo(0.2D);
    assertThat(edge.perLevel(2)).isEqualTo(0.3D);
    assertThat(edge.perLevel(3)).isEqualTo(0.4D);
  }

  @Test
  void nothingIsSpentBelowTheReserve() {
    learn(1);
    bench.player.setLevel(30);
    FakeLiving zombie = zombie(0.5D, 2.5D);

    hit(zombie);

    assertThat(zombie.damageTaken()).isZero();
    assertThat(bench.player.level()).isEqualTo(30);

    bench.player.setLevel(31);
    hit(zombie);
    assertThat(zombie.damageTaken()).isCloseTo(3.4D, within(1.0E-9D));
  }

  @Test
  void everyNonCurseLevelCountsUpToTwenty() {
    FakeItem seventeen = loadedAxe();
    seventeen.enchant("vanishing_curse", 1);
    assertThat(ArcaneEdge.countedLevels(seventeen, 20)).isEqualTo(17);

    FakeItem crowded = loadedAxe().enchant("smite", 5);
    assertThat(ArcaneEdge.countedLevels(crowded, 20)).isEqualTo(20);
  }

  @Test
  void overCapEnchantmentsAreClampedToTheVanillaMaximum() {
    FakeItem overCap = FakeItem.tool("netherite_axe", 2031).enchant("sharpness", 10);

    assertThat(ArcaneEdge.countedLevels(overCap, 20)).isEqualTo(5);
  }

  @Test
  void playersTakeOrdinaryDamageMobsTakeMagic() {
    learn(1);
    FakePlayer rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2.5D);

    EntityDamageByEntityEvent hit = hit(rival);

    assertThat(hit.damage()).isCloseTo(HIT + 3.4D, within(1.0E-9D));
    assertThat(rival.lastDamageType()).isNotEqualTo(MAGIC);
  }

  @Test
  void farmedMobsAndArmorStandsSpendAndGainNothing() {
    learn(3);
    FakeLiving farmed = zombie(0.5D, 2.5D);
    MobOrigin.record(farmed, CreatureSpawnEvent.Reason.SPAWNER);
    FakeLiving stand = new FakeLiving(Id.minecraft("armor_stand"), new Loc(bench.world, -0.5D, SignatureBench.Y, 2.5D));
    stand.trait(EntityTrait.ARMOR_STAND);
    bench.world.add(stand);
    int before = held();

    hit(farmed);
    hit(stand);

    assertThat(farmed.damageTaken()).isZero();
    assertThat(stand.damageTaken()).isZero();
    assertThat(held()).isEqualTo(before);
  }

  @Test
  void theCleaveArcCarriesItsShareOfTheBonus() {
    learn(1);
    SunderingCleave cleave = bench.upgrade("axes", SunderingCleave.class, 1);
    FakeLiving zombie = zombie(0.5D, 2.5D);
    FakeLiving beside = zombie(1.5D, 3.0D);

    hit(zombie);

    double share = cleave.getDamageShare(1);
    assertThat(beside.damageTaken()).isCloseTo((HIT + 3.4D) * share, within(1.0E-6D));
  }

  @Test
  void aHandWithoutEnchantmentsSpendsNothing() {
    learn(3);
    bench.player.holding(FakeItem.tool("iron_axe", 250));
    FakeLiving zombie = zombie(0.5D, 2.5D);
    int before = held();

    hit(zombie);

    assertThat(zombie.damageTaken()).isZero();
    assertThat(held()).isEqualTo(before);
  }

  private ArcaneEdge learn(int level) {
    bench.ability("axes", "enchanting", AbilitySlot.FIRST, level);
    return bench.handler("axes", "enchanting", AbilitySlot.FIRST, ArcaneEdge.class);
  }

  /** Sharpness V, Efficiency V, Unbreaking III, Mending and Fortune III: 17 levels. */
  private static FakeItem loadedAxe() {
    return FakeItem.tool("netherite_axe", 2031).enchant("sharpness", 5).enchant("efficiency", 5)
        .enchant("unbreaking", 3).enchant("mending", 1).enchant("fortune", 3);
  }

  private FakeLiving zombie(double x, double z) {
    FakeLiving zombie = MutationKit.zombie(bench.world, x, SignatureBench.Y, z);
    zombie.setAttributeBase(Attributes.MAX_HEALTH, 1000D);
    zombie.setHealth(1000D);
    return zombie;
  }

  private int held() {
    int level = bench.player.level();
    return ExperiencePoints.pointsAt(level) + Math.round(bench.player.expProgress() * ExperiencePoints.pointsToNext(level));
  }

  private EntityDamageByEntityEvent hit(LivingRef target) {
    EntityDamageByEntityEvent event = bench.adapt.post(new EntityDamageByEntityEvent(target, bench.player, bench.player,
        DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), HIT, false, FinalDamage.IDENTITY));
    bench.advance(1);
    return event;
  }
}
