package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.taming.TamingWildEmpathy;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Taming, second ability: Studied Taming adds a second tame roll for a studied animal. */
class StudiedTamingTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private DiscoveryMob wolf;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillTaming.class));
    wolf = bench.world.add(new DiscoveryMob(Id.minecraft("wolf"), new Loc(bench.world, 0.5D, SignatureBench.Y, 3.5D)));
    wolf.trait(EntityTrait.TAMEABLE);
    bench.platform.host().track(wolf);
    bench.player.holding(new FakeItem(Id.minecraft("bone"), 8));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aStudiedAnimalGetsASecondTameRoll() {
    StudiedTaming taming = study(1);
    taming.getConfig().bonusByLevel = new double[]{1D, 1D, 1D};

    feed();
    bench.advance(2);

    assertThat(DiscoveryBench.cued(bench) || wolf.tameOwner() != null).isTrue();
  }

  @Test
  void theTopLevelAddsMoreChance() {
    StudiedTaming taming = study(3);

    assertThat(taming.bonus(3)).isGreaterThan(taming.bonus(1));
  }

  @Test
  void anUnstudiedAnimalGetsNoSecondRoll() {
    bench.ability("discovery", "taming", AbilitySlot.SECOND, 3);
    DiscoveryBench.learn(bench, "taming", TamingWildEmpathy.ID, 1);
    bench.handler("discovery", "taming", AbilitySlot.SECOND, StudiedTaming.class).getConfig().bonusByLevel =
        new double[]{1D, 1D, 1D};

    feed();

    assertThat(DiscoveryBench.cued(bench)).isFalse();
  }

  private StudiedTaming study(int level) {
    bench.ability("discovery", "taming", AbilitySlot.SECOND, level);
    DiscoveryBench.learn(bench, "taming", TamingWildEmpathy.ID, 1);
    StudiedTaming taming = bench.handler("discovery", "taming", AbilitySlot.SECOND, StudiedTaming.class);
    taming.getConfig().studyMillisByLevel = new long[]{0L, 0L, 0L};
    taming.onTick();
    bench.advance(2);
    return taming;
  }

  private void feed() {
    bench.adapt.post(new PlayerInteractEntityEvent(bench.player, wolf, Hand.MAIN_HAND, null));
  }
}
