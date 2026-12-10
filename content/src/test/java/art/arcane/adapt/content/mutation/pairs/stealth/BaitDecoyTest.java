package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.decoy.Decoy;
import art.arcane.adapt.api.decoy.DecoyPort;
import art.arcane.adapt.api.decoy.DecoySpec;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Seaborne, third ability: Bait Decoy draws guardians and drowned in water. */
class BaitDecoyTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillSeaborne.class));
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(DecoyPort.class);
    bench.close();
  }

  @Test
  void aDecoyInWaterTurnsADrownedHuntingYouOntoItself() {
    bench.ability("stealth", "seaborne", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("stealth", "seaborne", AbilitySlot.THIRD, BaitDecoy.class)).isNotNull();
    bench.world.set(0, SignatureBench.Y, 0, "water");
    StealthPairMob drowned = StealthPairMob.at(bench.world, 20.5D, SignatureBench.Y, 0.5D, "drowned");
    drowned.setTarget(bench.player);

    FakeLiving decoy = PairTests.decoy(bench);

    assertThat(drowned.target()).isSameAs(decoy);
  }

  @Test
  void aDecoyOnDryLandLeavesTheDrownedAlone() {
    bench.ability("stealth", "seaborne", AbilitySlot.THIRD, 3);
    StealthPairMob drowned = StealthPairMob.at(bench.world, 20.5D, SignatureBench.Y, 0.5D, "drowned");
    drowned.setTarget(bench.player);

    PairTests.decoy(bench);

    assertThat(drowned.target()).isSameAs(bench.player);
  }

  @Test
  void aBaitWhoseDecoyIsGoneLeavesTheDrownedsGoalsOnceTheirTickIsOver() {
    AdaptPorts.install(DecoyPort.class, new StandingDecoys());
    bench.ability("stealth", "seaborne", AbilitySlot.THIRD, 1);
    bench.world.set(0, SignatureBench.Y, 0, "water");
    StealthPairMob drowned = StealthPairMob.at(bench.world, 20.5D, SignatureBench.Y, 0.5D, "drowned");
    StealthGoals goals = drowned.withGoals();
    drowned.setTarget(bench.player);
    FakeLiving decoy = PairTests.decoy(bench);
    assertThat(goals.has(AdaptIds.Goals.BAIT_DECOY)).isTrue();

    decoy.remove();
    goals.tick();
    assertThat(goals.has(AdaptIds.Goals.BAIT_DECOY)).isTrue();
    bench.advance(1);

    assertThat(goals.has(AdaptIds.Goals.BAIT_DECOY)).isFalse();
  }

  /** Registered decoys, as a platform with a decoy entity spawns them: a stand left at the spot. */
  private final class StandingDecoys implements DecoyPort {
    @Override
    public boolean available() {
      return true;
    }

    @Override
    public Optional<Decoy> spawn(PlayerRef owner, Loc at, DecoySpec spec) {
      FakeLiving stand = bench.world.add(new FakeLiving(Id.minecraft("armor_stand"), at));
      return Optional.of(new Decoy() {
        @Override
        public EntityRef entity() {
          return stand;
        }

        @Override
        public PlayerRef owner() {
          return owner;
        }

        @Override
        public DecoySpec spec() {
          return spec;
        }

        @Override
        public boolean active() {
          return stand.isValid();
        }

        @Override
        public int ageTicks() {
          return 0;
        }

        @Override
        public void extend(int ticks) {
        }

        @Override
        public void remove() {
          stand.remove();
        }
      });
    }
  }
}
