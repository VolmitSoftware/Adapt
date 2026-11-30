package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.adaptation.kinetics.KineticsSurfaceSkate;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.event.block.BlockBrushEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.RecordingFx;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Kinetics leading Discovery: Seismic Survey, Pocket Brushing and Mapped Ground. */
class DiscoveryPairsTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "discovery", SkillDiscovery.class);
    k.holdMace();
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void seismicSurveyShowsAnOreBelowTheImpact() {
    k.learn(AbilitySlot.FIRST, 1, SeismicSurvey.class);
    k.ground("stone");
    k.bench.world.set(0, Y - 4, 1, "iron_ore");

    k.smash(k.zombie(1.5D, 0.5D), 4F);
    k.bench.advance(12);

    assertThat(k.bench.platform.fx().particles()).anyMatch((RecordingFx.Particle particle) -> particle.spec().equals(Particles.END_ROD));
  }

  @Test
  void seismicSurveyMissesOresBeyondItsDepth() {
    k.learn(AbilitySlot.FIRST, 1, SeismicSurvey.class);
    k.ground("stone");
    k.bench.world.set(0, Y - 9, 0, "iron_ore");

    k.smash(k.zombie(1.5D, 0.5D), 4F);
    k.bench.advance(12);

    assertThat(k.bench.platform.fx().particles()).noneMatch((RecordingFx.Particle particle) -> particle.spec().equals(Particles.END_ROD));
  }

  @Test
  void pocketBrushingAddsAStrokeInPocketForm() {
    PocketBrushing ability = k.learn(AbilitySlot.SECOND, 1, PocketBrushing.class);
    ability.getConfig().fasterByLevel = new double[]{1D, 1D, 1D};
    k.bench.player.setAttributeBase(Attributes.SCALE, 0.5D);
    brushStroke();

    assertThat(k.bench.world.blockAt(0, Y, 2).state().property("dusted")).isEqualTo("2");
  }

  @Test
  void pocketBrushingNeedsPocketForm() {
    PocketBrushing ability = k.learn(AbilitySlot.SECOND, 1, PocketBrushing.class);
    ability.getConfig().fasterByLevel = new double[]{1D, 1D, 1D};
    brushStroke();

    assertThat(k.bench.world.blockAt(0, Y, 2).state().property("dusted")).isEqualTo("1");
  }

  @Test
  void pocketBrushingRollsArchaeologistAgainWhenABlockIsDone() {
    PocketBrushing ability = k.learn(AbilitySlot.SECOND, 1, PocketBrushing.class);
    ability.getConfig().secondRollByLevel = new double[]{1D, 1D, 1D};
    k.bench.player.setAttributeBase(Attributes.SCALE, 0.5D);
    k.bench.player.holding(FakeItem.empty());
    k.bench.world.set(0, Y, 2, "suspicious_sand");

    k.bench.adapt.post(new BlockBrushEvent(k.bench.player, k.bench.world.blockAt(0, Y, 2), FakeBlockState.of("sand")));
    k.bench.advance(2);

    assertThat(k.bench.player.inventory().contents()).anyMatch((ItemRef item) -> item != null && !item.isEmpty());
  }

  @Test
  void mappedGroundSpeedsSkatingOnALoggedBiome() {
    MappedGround ability = k.learn(AbilitySlot.THIRD, 1, MappedGround.class);
    k.bench.upgrade("discovery", ExplorersLuck.class, 1);
    skate();
    ability.getPlayer(k.bench.player).addStat("discovery.trailblazer.biome." + k.bench.world.blockAt(0, Y, 0).biome(), 1);

    move();

    assertThat(k.bench.player.modifier(Attributes.MOVEMENT_SPEED,
        AdaptAttributeService.get().modifierKey(ability.getId().toString(), "mapped-ground")).amount()).isEqualTo(0.1D);
  }

  @Test
  void mappedGroundSkipsANewBiome() {
    MappedGround ability = k.learn(AbilitySlot.THIRD, 1, MappedGround.class);
    k.bench.upgrade("discovery", ExplorersLuck.class, 1);
    skate();

    move();

    assertThat(k.bench.player.modifier(Attributes.MOVEMENT_SPEED,
        AdaptAttributeService.get().modifierKey(ability.getId().toString(), "mapped-ground"))).isNull();
  }

  private void brushStroke() {
    k.bench.world.set(new BlockPos(0, Y, 2), FakeBlockState.of("suspicious_sand").with("dusted", "1"));
    k.bench.adapt.post(new BlockBrushEvent(k.bench.player, k.bench.world.blockAt(0, Y, 2),
        FakeBlockState.of("suspicious_sand").with("dusted", "1")));
    k.bench.advance(2);
  }

  private void skate() {
    AdaptAttributeService.get().apply(k.bench.player, KineticsSurfaceSkate.ID.toString(), "slide",
        Attributes.FRICTION_MODIFIER, -0.5D, AttributeOperation.ADD_VALUE);
  }

  private void move() {
    Loc from = k.bench.player.location();
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, from, from.add(0.3D, 0D, 0D)));
  }
}
