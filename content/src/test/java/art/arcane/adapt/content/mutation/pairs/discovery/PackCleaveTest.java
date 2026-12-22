package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.platform.entity.EntityTrait;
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
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Discovery leading Axes, first ability: Pack Cleave spreads a studied species hit in full to its kin. A studied species
 * also takes Field Notes' small banked bonus on every hit, so full damage reads as the hit within half a point.
 */
class PackCleaveTest {
  private static final Id ZOMBIE = Id.minecraft("zombie");
  private static final double HIT = 10D;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillAxes.class));
    bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aStudiedSpeciesTakesTheFullHitAllAround() {
    learn(1);
    study(ZOMBIE, 0.1D);
    FakeLiving primary = zombie(0.5D, 2.5D);
    FakeLiving inArc = zombie(1.5D, 3.5D);
    FakeLiving aside = zombie(2.5D, 1.0D);
    List<AdaptEffectEvent> cues = DiscoveryBench.cues(bench, "pack_cleave");

    hit(primary);

    assertThat(inArc.damageTaken()).isCloseTo(HIT, within(0.5D));
    assertThat(aside.damageTaken()).isCloseTo(HIT, within(0.5D));
    assertThat(cues).hasSize(2);
  }

  @Test
  void anUnstudiedSpeciesTakesOnlyTheCleaveShare() {
    learn(1);
    FakeLiving primary = zombie(0.5D, 2.5D);
    FakeLiving inArc = zombie(1.5D, 3.5D);
    FakeLiving aside = zombie(2.5D, 1.0D);

    hit(primary);

    SunderingCleave cleave = PairAbility.owned(SunderingCleave.ID, SunderingCleave.class);
    assertThat(inArc.damageTaken()).isCloseTo(HIT * cleave.getDamageShare(1), within(0.5D));
    assertThat(aside.damageTaken()).isZero();
  }

  @Test
  void aCappedBankWidensTheReachByOneBlock() {
    learn(1);
    study(ZOMBIE, 0.1D);
    FakeLiving primary = zombie(0.5D, 2.5D);
    FakeLiving far = zombie(4.0D, 2.0D);

    hit(primary);
    assertThat(far.damageTaken()).isZero();

    study(ZOMBIE, 1000D);
    DiscoveryFieldNotes notes = PairAbility.owned(DiscoveryFieldNotes.ID, DiscoveryFieldNotes.class);
    assertThat(notes.capped(bench.player, ZOMBIE)).isTrue();
    bench.advance(1);
    hit(primary);

    assertThat(far.damageTaken()).isGreaterThanOrEqualTo(HIT);
  }

  @Test
  void theReachGrowsWithTheLevel() {
    learn(1);
    study(ZOMBIE, 0.1D);
    FakeLiving primary = zombie(0.5D, 2.5D);
    FakeLiving far = zombie(4.0D, 2.0D);

    hit(primary);
    assertThat(far.damageTaken()).isZero();

    bench.kit.learn("discovery", "axes", AbilitySlot.FIRST, 2);
    bench.advance(1);
    hit(primary);

    assertThat(far.damageTaken()).isCloseTo(HIT, within(0.5D));
  }

  @Test
  void aTamedWolfOfTheStruckSpeciesIsSpared() {
    learn(1);
    Id wolfType = Id.minecraft("wolf");
    study(wolfType, 0.1D);
    FakeLiving primary = creature("wolf", 0.5D, 2.5D);
    FakeLiving pet = creature("wolf", 2.5D, 1.0D);
    pet.trait(EntityTrait.TAMEABLE);
    pet.setTameOwner(UUID.randomUUID());

    hit(primary);

    assertThat(pet.damageTaken()).isZero();
  }

  @Test
  void aNameTaggedZombieIsSpared() {
    learn(1);
    study(ZOMBIE, 0.1D);
    FakeLiving primary = zombie(0.5D, 2.5D);
    FakeLiving named = zombie(2.5D, 1.0D);
    named.setCustomName("Bob", true);

    hit(primary);

    assertThat(named.damageTaken()).isZero();
  }

  @Test
  void aVillagerIsNeverStruck() {
    learn(1);
    Id villagerType = Id.minecraft("villager");
    study(villagerType, 0.1D);
    FakeLiving primary = creature("villager", 0.5D, 2.5D);
    FakeLiving other = creature("villager", 2.5D, 1.0D);

    hit(primary);

    assertThat(other.damageTaken()).isZero();
  }

  @Test
  void playersNeverTakeTheSpread() {
    learn(1);
    study(Id.minecraft("player"), 0.1D);
    FakePlayer struck = bench.platform.player("Struck", 0.5D, SignatureBench.Y, 2.5D);
    FakePlayer beside = bench.platform.player("Beside", 2.5D, SignatureBench.Y, 1.0D);
    List<AdaptEffectEvent> cues = DiscoveryBench.cues(bench, "pack_cleave");

    bench.adapt.post(new EntityDamageByEntityEvent(struck, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), HIT, false, FinalDamage.IDENTITY));
    bench.advance(2);

    assertThat(beside.health()).isEqualTo(beside.maxHealth());
    assertThat(cues).isEmpty();
  }

  @Test
  void aKillCarriesItsOverkillOnceIntoTheNearestKin() {
    learn(1);
    study(ZOMBIE, 0.1D);
    FakeLiving primary = zombie(0.5D, 2.5D);
    primary.setHealth(2D);
    FakeLiving nearest = zombie(2.5D, 2.0D);
    FakeLiving farther = zombie(-1.5D, 0.5D);

    hit(primary);

    double carried = (HIT - 2D) * 0.5D;
    assertThat(nearest.damageTaken()).isCloseTo(HIT + carried, within(0.5D));
    assertThat(farther.damageTaken()).isCloseTo(HIT, within(0.5D));
  }

  @Test
  void theTargetCapHoldsPerLevel() {
    learn(1);
    study(ZOMBIE, 0.1D);
    FakeLiving primary = zombie(0.5D, 2.5D);
    List<FakeLiving> kin = List.of(zombie(2.5D, 2.5D), zombie(2.5D, 1.5D), zombie(-1.5D, 2.5D), zombie(-1.5D, 1.5D),
        zombie(2.0D, 0.8D), zombie(-1.0D, 0.8D));

    hit(primary);

    long full = kin.stream().filter((FakeLiving other) -> other.damageTaken() >= HIT - 0.5D).count();
    assertThat(full).isEqualTo(4L);
  }

  @Test
  void aHitWithoutAnAxeSpreadsNothing() {
    learn(1);
    study(ZOMBIE, 0.1D);
    FakeLiving primary = zombie(0.5D, 2.5D);
    FakeLiving aside = zombie(2.5D, 1.0D);
    bench.player.holding(new FakeItem(Id.minecraft("stick"), 1));

    hit(primary);

    assertThat(aside.damageTaken()).isZero();
  }

  /** Pack Cleave at {@code level} on a mutated line with Sundering Cleave and Explorer's Luck. */
  private void learn(int level) {
    bench.ability("discovery", "axes", AbilitySlot.FIRST, level);
    assertThat(bench.handler("discovery", "axes", AbilitySlot.FIRST, PackCleave.class)).isNotNull();
    bench.upgrade("axes", SunderingCleave.class, 1);
    bench.upgrade("discovery", ExplorersLuck.class, 1);
  }


  private void study(Id species, double amount) {
    SpeciesNotes.record(PlayerApi.profile(bench.profile), species, amount, 1000D);
  }

  private FakeLiving zombie(double x, double z) {
    FakeLiving zombie = MutationKit.zombie(bench.world, x, SignatureBench.Y, z);
    zombie.setAttributeBase(Attributes.ARMOR, 0D);
    return zombie;
  }

  private FakeLiving creature(String type, double x, double z) {
    return bench.world.add(new FakeLiving(Id.minecraft(type), new Loc(bench.world, x, SignatureBench.Y, z)));
  }

  private void hit(FakeLiving target) {
    bench.kit.hit(bench.player, target, HIT, false);
    bench.advance(2);
  }
}
