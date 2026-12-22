package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.Environment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Nether, first ability: Ember Pellet makes Smoke Pellet clouds burn in the Nether. */
class EmberPelletTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillNether.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aCloudInTheNetherSetsMobsAlightAndFireproofsYou() {
    bench.ability("stealth", "nether", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("stealth", "nether", AbilitySlot.FIRST, EmberPellet.class)).isNotNull();
    bench.world.environment(Environment.NETHER, 0L);
    StealthPairMob mob = StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, 2.5D);

    PairTests.throwPellet(bench, "gunpowder");

    assertThat(mob.fireTicks()).isEqualTo(20);
    assertThat(bench.player.hasEffect(Id.minecraft("fire_resistance"))).isTrue();
  }

  @Test
  void aCloudInTheOverworldAwayFromFireDoesNotBurn() {
    bench.ability("stealth", "nether", AbilitySlot.FIRST, 3);
    StealthPairMob mob = StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, 2.5D);

    PairTests.throwPellet(bench, "gunpowder");

    assertThat(mob.fireTicks()).isZero();
  }

  @Test
  void eachPulseRaisesAnEmberInsteadOfTheOldBurstAndTheFirechargeSoundsOnce() {
    bench.ability("stealth", "nether", AbilitySlot.FIRST, 1);
    bench.world.environment(Environment.NETHER, 0L);
    List<AdaptEffectEvent> embers = StealthCueLog.cues(bench, "ember_pulse");
    List<AdaptEffectEvent> bursts = StealthCueLog.cues(bench, "pellet_burst");

    PairTests.throwPellet(bench, "gunpowder");
    bench.advance(200);

    assertThat(embers).isNotEmpty().allSatisfy((AdaptEffectEvent event) -> assertThat(event.args().flag("soul")).isFalse());
    assertThat(bursts).isEmpty();
    assertThat(bench.player.heardSounds().stream()
        .filter((Id sound) -> sound.equals(Id.minecraft("item.firecharge.use"))).count()).isEqualTo(1L);
  }

  @Test
  void soulFireNearTheCloudTurnsTheEmbersBlue() {
    bench.ability("stealth", "nether", AbilitySlot.FIRST, 1);
    bench.world.set(0, SignatureBench.Y, 2, "soul_fire");
    List<AdaptEffectEvent> embers = StealthCueLog.cues(bench, "ember_pulse");

    PairTests.throwPellet(bench, "gunpowder");

    assertThat(embers).isNotEmpty().allSatisfy((AdaptEffectEvent event) -> assertThat(event.args().flag("soul")).isTrue());
  }
}
