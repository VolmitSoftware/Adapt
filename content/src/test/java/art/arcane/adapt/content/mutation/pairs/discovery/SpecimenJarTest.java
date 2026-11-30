package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Brewing, third ability: Specimen Jar drops an ingredient from a first kill. */
class SpecimenJarTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private DiscoveryMob spider;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillBrewing.class));
    spider = bench.world.add(new DiscoveryMob(Id.minecraft("spider"), new Loc(bench.world, 2.5D, SignatureBench.Y, 0.5D)));
    spider.setKiller(bench.player);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aFirstKillDropsAnIngredient() {
    learn(1).getConfig().chanceByLevel = new double[]{1D, 1D, 1D};

    kill();

    assertThat(bench.count(Id.minecraft("spider_eye"))).isEqualTo(1);
  }

  @Test
  void theTopLevelDropsMoreOften() {
    SpecimenJar jar = learn(3);

    assertThat(jar.chance(3)).isGreaterThan(jar.chance(1));
  }

  @Test
  void aSpeciesAlreadyNotedDropsNothing() {
    learn(3).getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    SpeciesNotes.record(PlayerApi.profile(bench.profile), spider.type(), 0.5D, 10D);

    kill();

    assertThat(bench.count(Id.minecraft("spider_eye"))).isZero();
  }

  private SpecimenJar learn(int level) {
    bench.ability("discovery", "brewing", AbilitySlot.THIRD, level);
    bench.upgrade("discovery", ExplorersLuck.class, 1);
    return bench.handler("discovery", "brewing", AbilitySlot.THIRD, SpecimenJar.class);
  }

  private void kill() {
    bench.adapt.post(new EntityDeathEvent(spider, bench.player, bench.player, bench.player, DamageCause.ENTITY_ATTACK, List.of(), 0));
  }
}
