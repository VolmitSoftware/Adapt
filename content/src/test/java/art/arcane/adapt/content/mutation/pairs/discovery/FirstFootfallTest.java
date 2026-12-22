package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.player.DiscoveryKind;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.engine.adaptation.PlayerStateRegistry;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Kinetics, third ability: First Footfall softens the first landing after arriving in a biome. */
class FirstFootfallTest {
  private static final Id PLAINS = Id.minecraft("plains");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillKinetics.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void landingInAFreshBiomeHalvesTheFall() {
    learn(1);

    assertThat(fall().damage()).isEqualTo(4D);
  }

  @Test
  void theTopLevelTakesTheWholeFall() {
    learn(3);

    assertThat(fall().isCancelled()).isTrue();
  }

  @Test
  void aBiomeDiscoveryAlreadyKnowsCountsWhenFresh() {
    learn(1);
    PlayerApi.profile(bench.profile).discover(DiscoveryKind.BIOME, PLAINS.toString());

    assertThat(fall().damage()).isEqualTo(4D);
  }

  @Test
  void aFallInTheHomeBiomeAfterWalkingThereHurtsAsUsual() {
    learn(3);
    bench.adapt.post(new PlayerJoinEvent(bench.player));
    walk(5.5D);

    assertThat(fall().damage()).isEqualTo(8D);
  }

  @Test
  void theJoinBiomeIsNoArrival() {
    learn(3);
    bench.adapt.post(new PlayerJoinEvent(bench.player));

    assertThat(fall().damage()).isEqualTo(8D);
  }

  @Test
  void aBiomeLandedInBeforeLoggingOutIsNotFreshAfter() {
    learn(1);
    fall();
    PlayerStateRegistry.clearPlayer(bench.player.uuid());

    assertThat(fall().damage()).isEqualTo(8D);
  }

  @Test
  void onlyTheFirstFallAfterArrivingCounts() {
    learn(1);
    fall();

    assertThat(fall().damage()).isEqualTo(8D);
  }

  @Test
  void aBiomeLeftForTheWholeWindowCountsAgain() {
    FirstFootfall footfall = learn(1);
    fall();
    awayFromPlains(footfall, footfall.getConfig().biomeWindowMillis + 1_000L);

    assertThat(fall().damage()).isEqualTo(4D);
  }

  @Test
  void aBiomeLeftBrieflyDoesNotCountAgain() {
    FirstFootfall footfall = learn(1);
    fall();
    awayFromPlains(footfall, footfall.getConfig().biomeWindowMillis / 2);

    assertThat(fall().damage()).isEqualTo(8D);
  }

  @Test
  void aFreshArrivalOnFootIsKeptForTheNextLanding() {
    FirstFootfall footfall = learn(1);
    fall();
    awayFromPlains(footfall, footfall.getConfig().biomeWindowMillis + 1_000L);
    walk(5.5D);
    walk(9.5D);

    assertThat(fall().damage()).isEqualTo(4D);
  }

  private FirstFootfall learn(int level) {
    bench.ability("discovery", "kinetics", AbilitySlot.THIRD, level);
    return bench.handler("discovery", "kinetics", AbilitySlot.THIRD, FirstFootfall.class);
  }

  private void walk(double x) {
    Loc from = bench.player.location();
    Loc to = new Loc(bench.world, x, from.y(), from.z());
    bench.adapt.post(new PlayerMoveEvent(bench.player, from, to));
    bench.player.moveTo(to);
  }

  /** Moves the player's last time in plains back by {@code millis}, as if they had spent it elsewhere. */
  private void awayFromPlains(FirstFootfall footfall, long millis) {
    Map<Id, Long> times = footfall.seen.get(bench.player.uuid());
    times.computeIfPresent(PLAINS, (Id biome, Long last) -> last - millis);
  }

  private EntityDamageEvent fall() {
    return bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.FALL, Id.minecraft("fall"), 8D,
        FinalDamage.IDENTITY));
  }
}
