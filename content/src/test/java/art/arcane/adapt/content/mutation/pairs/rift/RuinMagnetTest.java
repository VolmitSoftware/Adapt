package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.upgraded.PocketRealm;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Discovery, third ability: Ruin Magnet reaches farther inside structures you have found. */
class RuinMagnetTest {
  private static final Id RUIN = Id.minecraft("trail_ruins");
  private static final Id JIGSAW = Id.minecraft("jigsaw");
  private static final Id GOLD = Id.minecraft("gold_ingot");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillDiscovery.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void sneakingInsideAFoundStructurePullsFarDropsIntoTheEnderChest() {
    RuinMagnet magnet = learn(1);
    standInRuin();
    found(magnet);
    FakeItemEntity drop = drop(7.5D);

    pulse(magnet);

    assertThat(drop.isValid()).isFalse();
    assertThat(bench.player.enderChest().contains(GOLD, 1)).isTrue();
  }

  @Test
  void theTopLevelReachesFarther() {
    RuinMagnet magnet = learn(1);
    standInRuin();
    found(magnet);
    FakeItemEntity drop = drop(11.5D);

    pulse(magnet);
    assertThat(drop.isValid()).isTrue();

    bench.kit.learn("rift", "discovery", AbilitySlot.THIRD, 3);
    pulse(magnet);
    assertThat(drop.isValid()).isFalse();
  }

  @Test
  void aStructureYouHaveNotFoundGivesNoReach() {
    RuinMagnet magnet = learn(3);
    standInRuin();
    FakeItemEntity drop = drop(3.5D);

    pulse(magnet);

    assertThat(drop.isValid()).isTrue();
  }

  @Test
  void outsideAnyStructureTheMagnetStaysOut() {
    RuinMagnet magnet = learn(3);
    found(magnet);
    FakeItemEntity drop = drop(3.5D);

    pulse(magnet);

    assertThat(drop.isValid()).isTrue();
  }

  private RuinMagnet learn(int level) {
    bench.ability("rift", "discovery", AbilitySlot.THIRD, level);
    bench.upgrade("rift", PocketRealm.class, 1);
    return bench.handler("rift", "discovery", AbilitySlot.THIRD, RuinMagnet.class);
  }

  private void standInRuin() {
    bench.world.structuresAt(new ChunkPos(0, 0), List.of(new GeneratedStructure(RUIN, JIGSAW,
        new Box(-16D, 40D, -16D, 32D, 80D, 32D))));
  }

  private void found(RuinMagnet magnet) {
    magnet.getPlayer(bench.player).addStat("discovery.trailblazer.structure." + RUIN, 1D);
  }

  private void pulse(RuinMagnet magnet) {
    bench.player.setSneaking(true);
    magnet.onTick();
    bench.advance(2);
  }

  private FakeItemEntity drop(double x) {
    return (FakeItemEntity) bench.world.dropItem(new Vec3(x, SignatureBench.Y, 0.5D), FakeItem.of("gold_ingot"));
  }
}
