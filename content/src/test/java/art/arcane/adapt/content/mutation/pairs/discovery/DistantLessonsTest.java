package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Ranged, third ability: Distant Lessons banks a far bow kill twice. */
class DistantLessonsTest {
  private static final double ONE_KILL = 0.25D;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillRanged.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aFarBowKillBanksTheSpecies() {
    learn(1);

    DiscoveryMob zombie = killFrom(35D);

    assertThat(SpeciesNotes.bankedBonus(PlayerApi.profile(bench.profile), zombie.type(), 99D)).isEqualTo(2D * ONE_KILL);
  }

  @Test
  void theTopLevelCountsCloserShots() {
    learn(3);

    DiscoveryMob zombie = killFrom(22D);

    assertThat(SpeciesNotes.bankedBonus(PlayerApi.profile(bench.profile), zombie.type(), 99D)).isEqualTo(2D * ONE_KILL);
  }

  @Test
  void aCloseShotAtTheFirstLevelBanksNothingExtra() {
    learn(1);

    DiscoveryMob zombie = killFrom(10D);

    assertThat(SpeciesNotes.bankedBonus(PlayerApi.profile(bench.profile), zombie.type(), 99D)).isEqualTo(ONE_KILL);
  }

  @Test
  void aDistantKillRevealsOnlyEligibleNeighboursOfTheSameSpecies() {
    learn(1);
    DiscoveryMob close = DiscoveryMob.zombie(bench, 6D, 35D);
    DiscoveryMob diagonal = DiscoveryMob.zombie(bench, 7.5D, 42D);
    DiscoveryMob wolf = DiscoveryMob.pet(bench, bench.player, 2D, 35D);

    DiscoveryMob victim = killFrom(35D);

    Id slow = Id.minecraft("slowness");
    assertThat(close.hasEffect(slow)).isTrue();
    assertThat(close.effect(slow).amplifier()).isEqualTo(1);
    assertThat(diagonal.hasEffect(slow)).isFalse();
    assertThat(wolf.hasEffect(slow)).isFalse();
    assertThat(victim.hasEffect(slow)).isFalse();
  }

  @Test
  void aShortRangeKillDoesNotSlowTheGroup() {
    learn(3);
    DiscoveryMob other = DiscoveryMob.zombie(bench, 3D, 10D);

    killFrom(10D);

    assertThat(other.hasEffect(Id.minecraft("slowness"))).isFalse();
  }

  private void learn(int level) {
    bench.ability("discovery", "ranged", AbilitySlot.THIRD, level);
    bench.upgrade("discovery", ExplorersLuck.class, 1);
  }

  private DiscoveryMob killFrom(double distance) {
    DiscoveryMob zombie = DiscoveryMob.zombie(bench, 0.5D, distance);
    zombie.setKiller(bench.player);
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(bench.world, 0.5D, SignatureBench.Y, distance)));
    arrow.setShooter(bench.player);
    bench.adapt.post(new EntityDeathEvent(zombie, bench.player, arrow, bench.player, DamageCause.PROJECTILE, List.of(), 0));
    bench.advance(2);
    return zombie;
  }
}
