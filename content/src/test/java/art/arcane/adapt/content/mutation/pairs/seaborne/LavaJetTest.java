package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Nether, second ability: Lava Jet jets you through lava with Fire Resistance. */
class LavaJetTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillNether.class, "nether");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aSneakInLavaWithFireResistanceJets() {
    sea.ability(AbilitySlot.SECOND, 1, LavaJet.class);
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    lava();
    sea.bench.player.addEffect(EffectInstance.of(Id.minecraft("fire_resistance"), 600, 0));

    sea.bench.adapt.post(new PlayerToggleSneakEvent(sea.bench.player, true));

    assertThat(sea.bench.player.velocity().lengthSquared()).isPositive();
  }

  @Test
  void withoutFireResistanceNothingHappens() {
    sea.ability(AbilitySlot.SECOND, 3, LavaJet.class);
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    lava();

    sea.bench.adapt.post(new PlayerToggleSneakEvent(sea.bench.player, true));

    assertThat(sea.bench.player.velocity().lengthSquared()).isZero();
  }

  @Test
  void withoutMaelstromThereIsNoJet() {
    sea.ability(AbilitySlot.SECOND, 3, LavaJet.class);
    lava();
    sea.bench.player.addEffect(EffectInstance.of(Id.minecraft("fire_resistance"), 600, 0));

    sea.bench.adapt.post(new PlayerToggleSneakEvent(sea.bench.player, true));

    assertThat(sea.bench.player.velocity().lengthSquared()).isZero();
  }

  private void lava() {
    sea.bench.world.set(new BlockPos(0, SignatureBench.Y, 0), FakeBlockState.of("lava"));
  }
}
