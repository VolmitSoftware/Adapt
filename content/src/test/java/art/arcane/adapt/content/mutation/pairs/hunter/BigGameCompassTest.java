package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.upgraded.Omniscience;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.entity.EntityTrait;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Discovery, first ability: Big Game Compass reads out nearby big game. */
class BigGameCompassTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "discovery", SkillDiscovery.class);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aRavagerWithinReachIsReadOutWithItsDistance() {
    hunter.learn(AbilitySlot.FIRST, 1);
    hunter.bench.upgrade("discovery", Omniscience.class, 1);
    hunter.mob("ravager", 0.5D, 40.5D, EntityTrait.MONSTER);

    hunter.tick(AbilitySlot.FIRST);

    assertThat(hunter.bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Ravager").contains("40"));
  }

  @Test
  void theTopLevelReachesFarther() {
    hunter.learn(AbilitySlot.FIRST, 3);
    hunter.bench.upgrade("discovery", Omniscience.class, 1);
    hunter.mob("warden", 0.5D, 100.5D, EntityTrait.MONSTER);

    hunter.tick(AbilitySlot.FIRST);

    assertThat(hunter.bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Warden"));
  }

  @Test
  void aRavagerPastTheFirstLevelReachIsNotShown() {
    hunter.learn(AbilitySlot.FIRST, 1);
    hunter.bench.upgrade("discovery", Omniscience.class, 1);
    hunter.mob("ravager", 0.5D, 90.5D, EntityTrait.MONSTER);

    hunter.tick(AbilitySlot.FIRST);

    assertThat(hunter.bench.player.actionBars()).noneSatisfy((String bar) -> assertThat(bar).contains("Ravager"));
  }

  @Test
  void withoutOmniscienceNothingIsShown() {
    hunter.learn(AbilitySlot.FIRST, 3);
    hunter.mob("ravager", 0.5D, 20.5D, EntityTrait.MONSTER);

    hunter.tick(AbilitySlot.FIRST);

    assertThat(hunter.bench.player.actionBars()).noneSatisfy((String bar) -> assertThat(bar).contains("Ravager"));
  }
}
