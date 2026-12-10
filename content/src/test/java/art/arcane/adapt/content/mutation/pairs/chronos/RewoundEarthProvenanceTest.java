package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.ChronosHourglassGuard;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlacements;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ground Rewound Earth puts back counts as placed, so digging it again pays no natural-ground XP. */
class RewoundEarthProvenanceTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillExcavation.class));
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void restoredGroundCountsAsPlaced() {
    bench.ability("chronos", "excavation", AbilitySlot.SECOND, 1);
    bench.world.set(new BlockPos(2, SignatureBench.Y, 0), FakeBlockState.of("dirt"));
    BlockRef dug = bench.world.blockAt(2, SignatureBench.Y, 0);
    bench.breakBlock(dug);
    bench.world.set(new BlockPos(2, SignatureBench.Y, 0), FakeBlockState.of("air"));
    bench.player.inventory().addItem(new FakeItem(Id.minecraft("dirt"), 1));

    bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.MAGIC, Id.minecraft("magic"), 0.1D,
        FinalDamage.IDENTITY));
    ChronosHourglassGuard.DEATH_SAVE.activate(bench.player, System.currentTimeMillis(), 60_000L);
    bench.adapt.post(new PlayerTeleportEvent(bench.player, bench.player.location(), bench.player.location(),
        TeleportCause.PLUGIN));
    bench.advance(40);

    assertThat(dug.type().path()).isEqualTo("dirt");
    assertThat(XpProvenance.isPlayerPlaced(dug)).isTrue();
  }
}
