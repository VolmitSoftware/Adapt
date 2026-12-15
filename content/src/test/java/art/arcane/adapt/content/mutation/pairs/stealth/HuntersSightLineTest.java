package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.fx.ViewerGlowPort;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.viewer.GlowColor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Stealth leading Ranged, third ability: Hunter's Sight Line outlines the mobs you aim toward. */
class HuntersSightLineTest {
  @TempDir
  Path data;

  private static final GlowLayer SIGHT = new GlowLayer(Id.adapt("glow/stealth_sight_line"), 150);
  private final ViewerGlowPort glow = mock(ViewerGlowPort.class);
  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillRanged.class));
    when(glow.isAvailable()).thenReturn(true);
    AdaptPorts.install(ViewerGlowPort.class, glow);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(ViewerGlowPort.class);
    bench.close();
  }

  @Test
  void aDrawnBowWhileSneakingMarksTheMobAhead() {
    bench.ability("stealth", "ranged", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("stealth", "ranged", AbilitySlot.THIRD, HuntersSightLine.class)).isNotNull();
    StealthPairMob mob = StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, 10.5D);
    draw();

    tick();

    verify(glow).set(SIGHT, mob, bench.player, GlowColor.GOLD);
    assertThat(bench.player.heardSounds()).isEmpty();
    bench.player.setHandRaised(false);
    tick();
    verify(glow).unset(SIGHT, mob, bench.player);
  }

  @Test
  void withNoBowDrawnNothingIsMarked() {
    bench.ability("stealth", "ranged", AbilitySlot.THIRD, 3);
    StealthPairMob mob = StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, 10.5D);
    bench.player.setSneaking(true);

    tick();

    verify(glow, never()).set(SIGHT, mob, bench.player, GlowColor.GOLD);
    assertThat(bench.player.heardSounds()).isEmpty();
  }

  private void tick() {
    bench.handler("stealth", "ranged", AbilitySlot.THIRD, HuntersSightLine.class).onTick();
    bench.advance(1);
  }

  private void draw() {
    bench.player.setSneaking(true);
    bench.player.setHandRaised(true);
    bench.player.setActiveItem(bench.platform.host().items().create(Id.minecraft("bow")));
  }
}
