package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.AbilityHitLiving;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Axes leading Discovery, first ability: Weak Grain opens each noted creature on the first axe hit. */
class WeakGrainTest {
  private static final Id ZOMBIE = Id.minecraft("zombie");
  private static final double HIT = 6D;

  @TempDir
  Path data;

  private AxesBench axes;
  private SignatureBench bench;
  private SunderingCleave cleave;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillDiscovery.class));
    bench = axes.bench;
    bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void theFirstHitOnANotedCreatureFullyShredsAndHitsHarder() {
    learn(1);
    study();
    FakeLiving brute = zombie(0.5D, 2.5D);
    List<AdaptEffectEvent> cues = axes.cues(AxesDeclarations.CUE_WEAK_GRAIN);

    double first = hit(brute).damage();
    double second = hit(brute).damage();

    assertThat(cleave.stacks(bench.player, brute)).isEqualTo(cleave.getMaxStacks(1));
    assertThat(first / second).isCloseTo(1.25D, within(1.0E-6D));
    assertThat(cues).hasSize(1);
  }

  @Test
  void theBonusGrowsWithTheLevel() {
    WeakGrain grain = learn(3);
    study();
    FakeLiving brute = zombie(0.5D, 2.5D);

    double first = hit(brute).damage();
    double second = hit(brute).damage();

    assertThat(first / second).isCloseTo(1.75D, within(1.0E-6D));
    assertThat(grain.bonus(1)).isEqualTo(0.25D);
    assertThat(grain.bonus(2)).isEqualTo(0.5D);
    assertThat(grain.bonus(3)).isEqualTo(0.75D);
  }

  @Test
  void anUnnotedSpeciesIsIgnored() {
    learn(3);
    FakeLiving brute = zombie(0.5D, 2.5D);

    assertThat(hit(brute).damage()).isCloseTo(HIT, within(1.0E-6D));
    assertThat(cleave.stacks(bench.player, brute)).isEqualTo(1);
  }

  @Test
  void eachCreatureOpensOncePerFight() {
    learn(1);
    study();
    FakeLiving brute = zombie(0.5D, 2.5D);
    List<AdaptEffectEvent> cues = axes.cues(AxesDeclarations.CUE_WEAK_GRAIN);

    double first = hit(brute).damage();
    double second = hit(brute).damage();
    double third = hit(brute).damage();

    assertThat(second).isLessThan(first);
    assertThat(third).isCloseTo(second, within(1.0E-6D));
    assertThat(cues).hasSize(1);
  }

  @Test
  void aCreatureOpensAgainAfterTenSecondsOutOfCombat() {
    learn(1);
    study();
    FakeLiving brute = zombie(0.5D, 2.5D);
    double first = hit(brute).damage();
    double second = hit(brute).damage();

    bench.advance(120);
    double stillFighting = hit(brute).damage();
    bench.advance(120);
    double keptInCombat = hit(brute).damage();
    bench.advance(205);
    double afterRest = hit(brute).damage();

    assertThat(stillFighting).isCloseTo(second, within(1.0E-6D));
    assertThat(keptInCombat).isCloseTo(second, within(1.0E-6D));
    assertThat(afterRest).isCloseTo(first, within(1.0E-6D));
  }

  @Test
  void playersAreExcluded() {
    learn(3);
    study();
    FakePlayer rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2.5D);
    rival.setAttributeBase(Attributes.ARMOR, 10D);
    SpeciesNotes.record(PlayerApi.profile(bench.profile), Id.minecraft("player"), 0.1D, 1000D);

    assertThat(hit(rival).damage()).isCloseTo(HIT, within(1.0E-6D));
    assertThat(cleave.stacks(bench.player, rival)).isLessThanOrEqualTo(1);
  }

  @Test
  void theArcOpensEveryNotedCreatureItStrikes() {
    learn(1);
    study();
    FakeLiving bone = skeleton(0.5D, 2.5D);
    FakeLiving beside = struckZombie(1.5D, 3.0D);
    List<double[]> arc = arcDamage(beside);

    hit(bone);
    assertThat(cleave.stacks(bench.player, beside)).isEqualTo(cleave.getMaxStacks(1));
    hit(bone);

    assertThat(arc).hasSize(2);
    assertThat(arc.get(0)[0]).isCloseTo(arc.get(1)[0], within(1.0E-6D));
    assertThat(arc.get(0)[1] / arc.get(1)[1]).isCloseTo(1.25D, within(1.0E-6D));
  }

  @Test
  void aRaisedSwingDoesNotRaiseItsArcTwice() {
    learn(1);
    study();
    FakeLiving brute = zombie(0.5D, 2.5D);
    FakeLiving beside = struckZombie(1.5D, 3.0D);
    List<double[]> arc = arcDamage(beside);

    hit(brute);

    assertThat(cleave.stacks(bench.player, beside)).isEqualTo(cleave.getMaxStacks(1));
    assertThat(arc).hasSize(1);
    assertThat(arc.get(0)[1]).isLessThan(arc.get(0)[0] * 1.25D);
  }

  /** An unnoted skeleton for the swing to strike, so only the arc meets a noted species. */
  private FakeLiving skeleton(double x, double z) {
    FakeLiving skeleton = new FakeLiving(Id.minecraft("skeleton"), new Loc(bench.world, x, SignatureBench.Y, z));
    skeleton.trait(EntityTrait.MONSTER);
    skeleton.trait(EntityTrait.ENEMY);
    skeleton.trait(EntityTrait.UNDEAD);
    skeleton.setAttributeBase(Attributes.MAX_HEALTH, 1000D);
    skeleton.setHealth(1000D);
    return bench.world.add(skeleton);
  }

  private WeakGrain learn(int level) {
    bench.ability("axes", "discovery", AbilitySlot.FIRST, level);
    cleave = bench.upgrade("axes", SunderingCleave.class, level);
    return bench.handler("axes", "discovery", AbilitySlot.FIRST, WeakGrain.class);
  }

  private void study() {
    bench.upgrade("discovery", ExplorersLuck.class, 1);
    SpeciesNotes.record(PlayerApi.profile(bench.profile), ZOMBIE, 0.1D, 1000D);
  }

  private FakeLiving zombie(double x, double z) {
    FakeLiving zombie = MutationKit.zombie(bench.world, x, SignatureBench.Y, z);
    zombie.setAttributeBase(Attributes.ARMOR, 10D);
    zombie.setAttributeBase(Attributes.MAX_HEALTH, 1000D);
    zombie.setHealth(1000D);
    return zombie;
  }

  /** A noted zombie that, as on a server, fires a damage event when the player's arc strikes it. */
  private FakeLiving struckZombie(double x, double z) {
    AbilityHitLiving zombie = new AbilityHitLiving(bench.adapt, cleave, ZOMBIE, new Loc(bench.world, x, SignatureBench.Y, z));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    zombie.trait(EntityTrait.UNDEAD);
    zombie.setAttributeBase(Attributes.ARMOR, 10D);
    zombie.setAttributeBase(Attributes.MAX_HEALTH, 1000D);
    zombie.setHealth(1000D);
    return bench.world.add(zombie);
  }

  /** The arc strikes on {@code target}: the damage before any handler and after every one. */
  private List<double[]> arcDamage(LivingRef target) {
    List<double[]> seen = new ArrayList<>();
    double[] before = new double[1];
    Object owner = new Object();
    bench.adapt.bus().register(owner, EntityDamageByEntityEvent.class, EventPriority.LOWEST, false,
        (EntityDamageByEntityEvent e) -> {
          if (e.entity().uuid().equals(target.uuid()) && AbilityDamage.dealing()) {
            before[0] = e.damage();
          }
        });
    bench.adapt.bus().register(owner, EntityDamageByEntityEvent.class, EventPriority.MONITOR, false,
        (EntityDamageByEntityEvent e) -> {
          if (e.entity().uuid().equals(target.uuid()) && AbilityDamage.dealing()) {
            seen.add(new double[]{before[0], e.damage()});
          }
        });
    return seen;
  }

  private EntityDamageByEntityEvent hit(LivingRef target) {
    EntityDamageByEntityEvent event = bench.adapt.post(new EntityDamageByEntityEvent(target, bench.player, bench.player,
        DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), HIT, false, FinalDamage.IDENTITY));
    bench.advance(1);
    return event;
  }
}
