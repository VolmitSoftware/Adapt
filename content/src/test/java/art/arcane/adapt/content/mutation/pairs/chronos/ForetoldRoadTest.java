package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.adaptation.discovery.FirstVisits;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.mutation.engine.MutationAdaptation;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.platform.world.LocatedStructure;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.RecordingFx;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Discovery, third ability: Foretold Road walks a ghost toward the nearest undiscovered structure. */
class ForetoldRoadTest {
  private static final double STORED = 300D;
  private static final Id JIGSAW = Id.minecraft("jigsaw");
  private static final Id MONUMENT_TYPE = Id.minecraft("ocean_monument");
  private static final Id VILLAGE = Id.minecraft("village_plains");
  private static final Id TRIALS = Id.minecraft("trial_chambers");
  private static final Id MONUMENT = Id.minecraft("monument");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillDiscovery.class));
    bench.player.holding(FakeItem.of("compass"));
    bench.player.inventory().setOffHand(ChronoTimeBottle.withStoredSeconds(STORED));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void ghostHeadsForTheNearestUndiscoveredStructure() {
    ForetoldRoad road = learn(1);
    bench.world.nearestStructure(JIGSAW, at(600D), VILLAGE);
    bench.world.nearestStructure(MONUMENT_TYPE, at(300D), MONUMENT);

    LocatedStructure found = road.nearest(bench.player, profile(), 1);
    use();

    assertThat(found).isNotNull();
    assertThat(found.structure()).isEqualTo(MONUMENT);
    assertThat(stored()).isCloseTo(STORED - 120D, within(1.0E-6D));
    Loc ghost = road.ghostAt(bench.player, found.at());
    assertThat(ghost.x()).isCloseTo(bench.player.location().x() + 20D, within(1.0E-6D));
  }

  @Test
  void discoveredKindsAreSkipped() {
    ForetoldRoad road = learn(1);
    bench.world.nearestStructure(JIGSAW, at(600D), VILLAGE);
    bench.world.nearestStructure(MONUMENT_TYPE, at(300D), MONUMENT);
    discover(MONUMENT);

    LocatedStructure found = road.nearest(bench.player, profile(), 1);

    assertThat(found).isNotNull();
    assertThat(found.structure()).isEqualTo(VILLAGE);
  }

  @Test
  void nothingInRangeRefundsTheCost() {
    ForetoldRoad road = learn(1);
    bench.world.nearestStructure(JIGSAW, at(600D), TRIALS);
    discover(TRIALS);

    use();

    assertThat(stored()).isCloseTo(STORED, within(1.0E-6D));
    assertThat(bench.ready(road)).isTrue();
  }

  @Test
  void ghostIsVisibleOnlyToTheCaster() {
    learn(1);
    FakePlayer other = bench.platform.player("Watcher", 4.5D, SignatureBench.Y, 0.5D);
    bench.adapt.join(other);
    bench.world.nearestStructure(JIGSAW, at(600D), VILLAGE);
    bench.platform.fx().clear();

    use();
    bench.advance(10);

    List<RecordingFx.Particle> drawn = bench.platform.fx().particles();
    assertThat(drawn).isNotEmpty();
    assertThat(drawn).allMatch((RecordingFx.Particle p) -> bench.player.equals(p.viewer()));
  }

  @Test
  void cooldownByLevel() {
    ForetoldRoad road = learn(1);
    bench.world.nearestStructure(JIGSAW, at(600D), VILLAGE);

    use();

    assertThat(bench.ready(road)).isFalse();
    MutationAdaptation adaptation = bench.kit.adaptation("chronos", "discovery", AbilitySlot.THIRD);
    assertThat(adaptation.getCooldownMillis(1)).isEqualTo(300_000L);
    assertThat(adaptation.getCooldownMillis(2)).isEqualTo(180_000L);
    assertThat(adaptation.getCooldownMillis(3)).isEqualTo(120_000L);
  }

  @Test
  void searchIsLimitedToTheRange() {
    ForetoldRoad road = learn(1);
    bench.world.nearestStructure(JIGSAW, at(1_500D), VILLAGE);

    assertThat(road.nearest(bench.player, profile(), 1)).isNull();
    assertThat(road.nearest(bench.player, profile(), 2)).isNotNull();
  }

  @Test
  void aSecondUseWaitsForTheCooldown() {
    learn(3);
    bench.world.nearestStructure(JIGSAW, at(600D), VILLAGE);
    use();
    double afterFirst = stored();

    use();

    assertThat(stored()).isCloseTo(afterFirst, within(1.0E-6D));
  }

  @Test
  void withoutACompassNothingHappens() {
    learn(1);
    bench.world.nearestStructure(JIGSAW, at(600D), VILLAGE);
    bench.player.holding(FakeItem.of("stick"));

    use();

    assertThat(stored()).isCloseTo(STORED, within(1.0E-6D));
  }

  private ForetoldRoad learn(int level) {
    return (ForetoldRoad) bench.ability("chronos", "discovery", AbilitySlot.THIRD, level).getSignature();
  }

  private PlayerProfile profile() {
    return AdaptApi.players().find(bench.player).orElseThrow();
  }

  private Loc at(double east) {
    return new Loc(bench.world, bench.player.location().x() + east, SignatureBench.Y, 0.5D);
  }

  /** Logs a first visit to the structure, after the biome visit the first record takes. */
  private void discover(Id structure) {
    List<GeneratedStructure> around = List.of(new GeneratedStructure(structure, JIGSAW, new Box(0D, 0D, 0D, 1D, 1D, 1D)));
    FirstVisits.record(profile(), bench.player, around);
    FirstVisits.record(profile(), bench.player, around);
    assertThat(FirstVisits.logged(profile(), structure)).isTrue();
  }

  private double stored() {
    return ChronoTimeBottle.getStoredSeconds(bench.player.inventory().offHand());
  }

  private void use() {
    bench.player.setSneaking(true);
    AuraBench.use(bench, null);
    bench.player.setSneaking(false);
  }
}
