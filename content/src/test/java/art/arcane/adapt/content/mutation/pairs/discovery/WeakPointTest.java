package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Unarmed, second ability: Weak Point slows and weakens a never-killed species on the first punch. */
class WeakPointTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private DiscoveryMob zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillUnarmed.class));
    zombie = DiscoveryMob.zombie(bench, 1.5D, 0.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aDeliberatePunchExposesAFamiliarSpeciesOnlyOnce() {
    bench.ability("discovery", "unarmed", AbilitySlot.SECOND, 3);
    SpeciesNotes.record(PlayerApi.profile(bench.profile), zombie.type(), 0.5D, 10D);
    bench.player.setSneaking(true);
    bench.kit.hit(bench.player, zombie, 2D, false);
    assertThat(zombie.effect(Id.minecraft("weakness")).durationTicks()).isEqualTo(180);
    zombie.removeEffect(Id.minecraft("weakness"));
    bench.kit.hit(bench.player, zombie, 2D, false);
    assertThat(zombie.hasEffect(Id.minecraft("weakness"))).isFalse();
  }

  @Test
  void theFirstPunchOnANewSpeciesFindsItsWeakPoint() {
    bench.ability("discovery", "unarmed", AbilitySlot.SECOND, 1);

    bench.kit.hit(bench.player, zombie, 2D, false);

    assertThat(zombie.effect(Id.minecraft("slowness")).durationTicks()).isEqualTo(100);
    assertThat(zombie.hasEffect(Id.minecraft("weakness"))).isTrue();
  }

  @Test
  void theTopLevelHoldsItLonger() {
    bench.ability("discovery", "unarmed", AbilitySlot.SECOND, 3);

    bench.kit.hit(bench.player, zombie, 2D, false);

    assertThat(zombie.effect(Id.minecraft("slowness")).durationTicks()).isEqualTo(180);
  }

  @Test
  void aNormalPunchLeavesAKnownSpeciesAlone() {
    bench.ability("discovery", "unarmed", AbilitySlot.SECOND, 3);
    SpeciesNotes.record(PlayerApi.profile(bench.profile), zombie.type(), 0.5D, 10D);

    bench.kit.hit(bench.player, zombie, 2D, false);

    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isFalse();
  }
}
