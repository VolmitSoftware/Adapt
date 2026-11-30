package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.GeneratedStructure;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Trag'oul, third ability: Pilgrim's Servant raises a servant on a first structure visit. */
class PilgrimsServantTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillTragOul.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aNewStructureRaisesAServant() {
    PilgrimsServant servant = learn(1);
    inStructure();

    visit(servant);

    assertThat(bench.world.entities().stream().anyMatch((entity) -> entity.type().path().equals("skeleton"))).isTrue();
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

    assertThat(bench.world.entities().stream().anyMatch((entity) -> entity.type().path().equals("skeleton"))).isFalse();
  }

  private PilgrimsServant learn(int level) {
    bench.ability("discovery", "tragoul", AbilitySlot.THIRD, level);
    return bench.handler("discovery", "tragoul", AbilitySlot.THIRD, PilgrimsServant.class);
  }

  private void inStructure() {
    bench.world.structuresAt(new ChunkPos(0, 0), List.of(new GeneratedStructure(Id.minecraft("desert_pyramid"),
        Id.minecraft("desert_pyramid"), new Box(-10D, 0D, -10D, 10D, 120D, 10D))));
    art.arcane.adapt.engine.player.PlayerApi.profile(bench.profile).addStat("discovery.pairs.pilgrims-servant.biome.minecraft:plains", 1);
  }

  private void visit(PilgrimsServant servant) {
    DiscoveryBench.seeded(bench, "pilgrims-servant");
    servant.onTick();
    bench.advance(2);
  }
}
