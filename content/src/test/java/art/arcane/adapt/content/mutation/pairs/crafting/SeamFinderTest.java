package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.adaptation.discovery.InsightLens;
import art.arcane.adapt.content.adaptation.discovery.upgraded.Omniscience;
import art.arcane.adapt.content.mutation.pairs.CombatMath;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.platform.viewer.ViewerHost;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Crafting leading Discovery, second ability: Seam Finder opens a studied creature's armor to a crafted weapon. */
class SeamFinderTest {
  private static final double ARMOR = 10D;
  private static final long READOUT_GAP_MILLIS = 520L;

  @TempDir
  Path data;

  private SignatureBench bench;
  private MockedStatic<InsightLens> lens;
  private Clock clock;
  private Omniscience omniscience;
  private int reads;

  @BeforeEach
  void start() {
    ViewerHost viewers = mock(ViewerHost.class);
    when(viewers.canSee(any(PlayerRef.class), any(EntityRef.class))).thenReturn(true);
    bench = new SignatureBench(TestPlatform.builder(data).viewers(viewers).build(),
        List.of(SkillCrafting.class, SkillDiscovery.class));
    lens = mockStatic(InsightLens.class, CALLS_REAL_METHODS);
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
  }

  @AfterEach
  void stop() {
    lens.close();
    bench.close();
  }

  @Test
  void aHitBeforeTheStudyCompletesLandsAsUsual() {
    learn(1);
    FakeLiving brute = creature("piglin_brute", 4.5D);
    holdOwnSword();

    look(brute);
    clock.advance(500L);

    assertThat(swing(brute, 6D).damage()).isEqualTo(6D);
  }

  @Test
  void aStudiedCreatureTakesTheHitThroughItsArmorAsACritical() {
    learn(1);
    FakeLiving brute = creature("piglin_brute", 4.5D);
    holdOwnSword();
    List<AdaptEffectEvent> cues = new ArrayList<>();
    bench.adapt.bus().register(new Object(), AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (CraftingPairCues.SEAM_FINDER.equals(event.cue())) {
        cues.add(event);
      }
    });

    look(brute);
    clock.advance(1000L);
    EntityDamageByEntityEvent hit = swing(brute, 6D);

    assertThat(CombatMath.armorReduced(hit.damage(), ARMOR, 0D)).isCloseTo(9D, within(1.0E-3D));
    assertThat(cues).isNotEmpty();
  }

  @Test
  void theStudyHoldsForSixSecondsAfterTheReadoutMovesOn() {
    learn(1);
    FakeLiving brute = creature("piglin_brute", 4.5D);
    FakeLiving other = creature("zombie", 6.5D);
    holdOwnSword();

    look(brute);
    clock.advance(1000L);
    assertThat(seamed(swing(brute, 6D))).isTrue();
    look(other);
    clock.advance(6100L);

    assertThat(swing(brute, 6D).damage()).isEqualTo(6D);
  }

  @Test
  void anArrowFromACraftedBowCounts() {
    learn(1);
    FakeLiving brute = creature("piglin_brute", 4.5D);
    ItemRef bow = FakeItem.tool("bow", 384);
    Forging.stamp(bow, bench.player);
    FakeProjectile arrow = new FakeProjectile(Id.minecraft("arrow"), bench.player.location().add(0D, 1.5D, 1D));
    arrow.setShooter(bench.player);

    look(brute);
    clock.advance(1000L);
    bench.adapt.post(new EntityShootBowEvent(bench.player, bow, new FakeItem(Id.minecraft("arrow"), 1), arrow,
        Hand.MAIN_HAND, 1F, true));
    EntityDamageByEntityEvent shot = bench.adapt.post(new EntityDamageByEntityEvent(brute, arrow,
        bench.player, DamageCause.PROJECTILE, Id.minecraft("arrow"), 6D, false, FinalDamage.IDENTITY));

    assertThat(seamed(shot)).isTrue();
  }

  @Test
  void aWeaponSomeoneElseMadeDoesNothing() {
    learn(3);
    FakeLiving brute = creature("piglin_brute", 4.5D);
    bench.player.inventory().setMainHand(FakeItem.tool("iron_sword", 250));

    look(brute);
    clock.advance(1000L);

    assertThat(swing(brute, 6D).damage()).isEqualTo(6D);
  }

  @Test
  void aPlayerLosesOnlyPartOfTheirArmorAndTakesNoCritical() {
    learn(1);
    FakePlayer rival = bench.platform.player("Rival", 0.5D, 61D, 4.5D);
    rival.setAttributeBase(Attributes.ARMOR, 20D);
    rival.setAttributeBase(Attributes.ARMOR_TOUGHNESS, 0D);
    holdOwnSword();

    look(rival);
    clock.advance(1000L);
    EntityDamageByEntityEvent hit = swing(rival, 6D);

    double wanted = 0.25D * 6D + 0.75D * CombatMath.armorReduced(6D, 20D, 0D);
    assertThat(CombatMath.armorReduced(hit.damage(), 20D, 0D)).isCloseTo(wanted, within(1.0E-3D));
  }

  @Test
  void theTopLevelBitesFurtherIntoAPlayersArmor() {
    learn(3);
    FakePlayer rival = bench.platform.player("Rival", 0.5D, 61D, 4.5D);
    rival.setAttributeBase(Attributes.ARMOR, 20D);
    rival.setAttributeBase(Attributes.ARMOR_TOUGHNESS, 0D);
    holdOwnSword();

    look(rival);
    clock.advance(1000L);
    EntityDamageByEntityEvent hit = swing(rival, 6D);

    double wanted = 0.5D * 6D + 0.5D * CombatMath.armorReduced(6D, 20D, 0D);
    assertThat(CombatMath.armorReduced(hit.damage(), 20D, 0D)).isCloseTo(wanted, within(1.0E-3D));
  }

  @Test
  void oneTargetOpensOnlyOncePerSpacing() {
    learn(1);
    FakeLiving brute = creature("piglin_brute", 4.5D);
    holdOwnSword();

    look(brute);
    clock.advance(1000L);
    assertThat(seamed(swing(brute, 6D))).isTrue();
    assertThat(swing(brute, 6D).damage()).isEqualTo(6D);
    clock.advance(6000L);
    look(brute);
    clock.advance(1000L);

    assertThat(seamed(swing(brute, 6D))).isTrue();
  }

  @Test
  void aReadoutThatCompletesTheStudyKeepsItAfterLookingAway() {
    learn(1);
    FakeLiving brute = creature("piglin_brute", 4.5D);
    FakeLiving other = creature("zombie", 6.5D);
    holdOwnSword();

    look(brute);
    clock.advance(1100L);
    read();
    look(other);
    clock.advance(2000L);

    assertThat(seamed(swing(brute, 6D))).isTrue();
  }

  @Test
  void theStatsAreTheStudyTheArmorShareAndTheSpacing() {
    SeamFinder seam = learn(1);
    StatLines stats = new StatLines();

    seam.addSignatureStats(1, stats);

    assertThat(stats.lines()).hasSize(3);
  }

  private SeamFinder learn(int level) {
    bench.ability("crafting", "discovery", AbilitySlot.SECOND, level);
    SeamFinder seam = bench.handler("crafting", "discovery", AbilitySlot.SECOND, SeamFinder.class);
    omniscience = bench.upgrade("discovery", Omniscience.class, 1);
    return seam;
  }

  private FakeLiving creature(String type, double z) {
    FakeLiving creature = new FakeLiving(Id.minecraft(type), new Loc(bench.world, 0.5D, 61D, z));
    creature.setAttributeBase(Attributes.ARMOR, ARMOR);
    creature.setAttributeBase(Attributes.ARMOR_TOUGHNESS, 0D);
    creature.setAttributeBase(Attributes.MAX_HEALTH, 1000D);
    creature.setHealth(1000D);
    bench.platform.host().track(creature);
    return creature;
  }

  private void holdOwnSword() {
    ItemRef sword = FakeItem.tool("iron_sword", 250);
    Forging.stamp(sword, bench.player);
    bench.player.inventory().setMainHand(sword);
  }

  /** Rests the readout on {@code target}: the lens finds it and Omniscience runs one readout. */
  private void look(LivingRef target) {
    lens.when(() -> InsightLens.lookTarget(any(PlayerRef.class), any(Loc.class), anyDouble())).thenReturn(target);
    read();
  }

  /** One Omniscience readout; its throttle runs on wall time, so a second readout waits it out. */
  private void read() {
    if (reads++ > 0) {
      try {
        Thread.sleep(READOUT_GAP_MILLIS);
      } catch (InterruptedException interrupted) {
        Thread.currentThread().interrupt();
      }
    }
    omniscience.onTick();
    bench.advance(1);
  }

  private boolean seamed(EntityDamageByEntityEvent hit) {
    return hit.damage() > 6D;
  }

  private EntityDamageByEntityEvent swing(EntityRef target, double damage) {
    return bench.adapt.post(new EntityDamageByEntityEvent(target, bench.player, bench.player,
        DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), damage, false, FinalDamage.IDENTITY));
  }

  /** A wall clock that only moves when told to. */
  private static final class Clock implements AdaptClock {
    private long millis;

    private Clock(long millis) {
      this.millis = millis;
    }

    void advance(long by) {
      millis += by;
    }

    @Override
    public long millis() {
      return millis;
    }

    @Override
    public long tick() {
      return millis / 50L;
    }
  }
}
