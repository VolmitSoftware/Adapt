package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.TemporalFreezeRegistry;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Chronos, second ability: Frozen Bolt holds mobs Storm Strike strikes. */
class FrozenBoltTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillChronos.class, "chronos");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aStruckMobIsHeldThenLetGo() {
    sea.ability(AbilitySlot.SECOND, 1, FrozenBolt.class);
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    sea.inWater(false);
    SeaMob mob = sea.bench.world.add(new SeaMob(Id.minecraft("zombie"), new Loc(sea.bench.world, 1.5D, SignatureBench.Y, 0.5D)));

    sea.stormPunch(mob, 1D);
    sea.bench.advance(1);
    boolean held = !mob.hasAi();
    sea.bench.advance(40);

    assertThat(held).isTrue();
    assertThat(mob.hasAi()).isTrue();
  }

  @Test
  void aFreezeThatOutlastsTheBoltKeepsTheMobHeldThenRestoresItsAi() {
    sea.ability(AbilitySlot.SECOND, 1, FrozenBolt.class);
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    sea.inWater(false);
    SeaMob mob = sea.bench.world.add(new SeaMob(Id.minecraft("zombie"), new Loc(sea.bench.world, 1.5D, SignatureBench.Y, 0.5D)));

    sea.stormPunch(mob, 1D);
    sea.bench.advance(1);
    TemporalFreezeRegistry.Lease field = TemporalFreezeRegistry.acquire(mob);
    mob.setAi(false);
    sea.bench.advance(40);
    boolean stillHeld = !mob.hasAi();
    TemporalFreezeRegistry.release(mob, field, null);

    assertThat(stillHeld).isTrue();
    assertThat(mob.hasAi()).isTrue();
  }

  @Test
  void lightningWithoutAHitHoldsNothing() {
    sea.ability(AbilitySlot.SECOND, 3, FrozenBolt.class);
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    SeaMob mob = sea.bench.world.add(new SeaMob(Id.minecraft("zombie"), new Loc(sea.bench.world, 1.5D, SignatureBench.Y, 0.5D)));

    sea.lightning(mob);
    sea.bench.advance(1);

    assertThat(mob.hasAi()).isTrue();
  }
}
