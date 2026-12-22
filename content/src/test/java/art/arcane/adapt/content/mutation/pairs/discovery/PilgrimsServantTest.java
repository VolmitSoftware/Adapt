package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSkeletalServant;
import art.arcane.adapt.content.mutation.pairs.PairCooldowns;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.GeneratedStructure;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Trag'oul, third ability: Pilgrim's Servant raises a servant on stepping into a structure. */
class PilgrimsServantTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillTragOul.class));
    bench.world.spawns(Id.minecraft("skeleton"), (Loc at) -> new DiscoveryMob(Id.minecraft("skeleton"), at));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aStepIntoAStructureRaisesAServant() {
    PilgrimsServant servant = learn(1);
    inStructure();

    visit(servant);

    assertThat(servants()).isEqualTo(1);
  }

  @Test
  void stayingInsideRaisesNoSecondServant() {
    PilgrimsServant servant = learn(1);
    PairCooldowns.set(servant, 0L);
    roomForAnotherServant();
    inStructure();
    visit(servant);

    visit(servant);
    visit(servant);

    assertThat(servants()).isEqualTo(1);
  }

  @Test
  void reEnteringWithinTheWindowRaisesNothing() {
    PilgrimsServant servant = learn(1);
    PairCooldowns.set(servant, 0L);
    roomForAnotherServant();
    inStructure();
    visit(servant);
    stand(40.5D);
    visit(servant);
    away(servant, servant.getConfig().revisitMillis / 2);

    stand(0.5D);
    visit(servant);

    assertThat(servants()).isEqualTo(1);
  }

  @Test
  void reEnteringAfterTheWindowRaisesAServant() {
    PilgrimsServant servant = learn(1);
    PairCooldowns.set(servant, 0L);
    roomForAnotherServant();
    inStructure();
    visit(servant);
    stand(40.5D);
    visit(servant);
    away(servant, servant.getConfig().revisitMillis + 1_000L);

    stand(0.5D);
    visit(servant);

    assertThat(servants()).isEqualTo(2);
  }

  @Test
  void aKnownStructureTypeStillCounts() {
    PilgrimsServant servant = learn(1);
    inStructure();
    PlayerApi.profile(bench.profile).addStat("discovery.trailblazer.structure.minecraft:desert_pyramid", 1);
    PlayerApi.profile(bench.profile).addStat("discovery.pairs.pilgrims-servant.structure.minecraft:desert_pyramid", 1);

    visit(servant);

    assertThat(servants()).isEqualTo(1);
  }

  @Test
  void aSecondEntryWaitsForTheCooldown() {
    PilgrimsServant servant = learn(1);
    roomForAnotherServant();
    inStructure();
    visit(servant);
    assertThat(servant.cooldownMillis(1)).isEqualTo(90_000L);
    assertThat(bench.ready(servant)).isFalse();
    stand(40.5D);
    visit(servant);
    away(servant, servant.getConfig().revisitMillis + 1_000L);

    stand(0.5D);
    visit(servant);

    assertThat(servants()).isEqualTo(1);
  }

  @Test
  void anAirborneStepWaitsForTheLanding() {
    PilgrimsServant servant = learn(1);
    inStructure();
    bench.player.setOnGround(false);
    visit(servant);
    assertThat(servants()).isZero();

    bench.player.setOnGround(true);
    visit(servant);

    assertThat(servants()).isEqualTo(1);
  }

  @Test
  void theTopLevelKeepsTheServantLonger() {
    PilgrimsServant servant = learn(3);

    assertThat(servant.lifetimeTicks(3)).isGreaterThan(servant.lifetimeTicks(1));
  }

  @Test
  void aNewBiomeAloneRaisesNothing() {
    PilgrimsServant servant = learn(3);

    visit(servant);

    assertThat(servants()).isZero();
  }

  private PilgrimsServant learn(int level) {
    bench.ability("discovery", "tragoul", AbilitySlot.THIRD, level);
    bench.player.setOnGround(true);
    return bench.handler("discovery", "tragoul", AbilitySlot.THIRD, PilgrimsServant.class);
  }

  // The test advances the visit clock without expiring the first servant. A full pack would mask a second entry.
  private void roomForAnotherServant() {
    assertThat(DiscoveryBench.learn(bench, "tragoul", TragoulSkeletalServant.ID, 2).getActiveLevel(bench.player))
        .isGreaterThanOrEqualTo(2);
  }

  private void inStructure() {
    bench.world.structuresAt(new ChunkPos(0, 0), List.of(new GeneratedStructure(Id.minecraft("desert_pyramid"),
        Id.minecraft("desert_pyramid"), new Box(-10D, 0D, -10D, 10D, 120D, 10D))));
  }

  private void stand(double x) {
    bench.player.moveTo(new Loc(bench.world, x, SignatureBench.Y, 0.5D));
  }

  /** Moves every remembered stay back by {@code millis}, as if that long had passed outside. */
  private void away(PilgrimsServant servant, long millis) {
    for (Map<String, Long> times : servant.entered.values()) {
      times.replaceAll((String key, Long last) -> last - millis);
    }
  }

  private void visit(PilgrimsServant servant) {
    servant.onTick();
    bench.advance(2);
  }

  private long servants() {
    return bench.world.entities().stream().filter((entity) -> entity.type().path().equals("skeleton")).count();
  }
}
