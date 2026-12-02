package art.arcane.adapt.content.golem.plinth;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.content.golem.GolemRuneType;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.invocation.Invocation;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;

class InfusionVisualsTest {
  private static final UUID WORLD = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
  private static final PlinthSpot CENTER = new PlinthSpot(WORLD, 8, 64, 8);
  private static final String SWIFTNESS = "golemancy:rune/swiftness/1";
  private static final double EPSILON = 1.0E-9D;
  /** Particle shapes the vortex no longer draws: its fallback is a display rig, with particles only as accents. */
  private static final Set<String> SHAPES = Set.of("ring", "orbit", "helix", "arc", "line", "dome", "dustRing", "dustHelix",
      "column", "trail");

  private final PlinthHost host = mock(PlinthHost.class);
  private final List<FxEmitter> emitters = new ArrayList<>();
  private final List<FxCue> cues = new ArrayList<>();
  private final InfusionVisuals visuals = new InfusionVisuals(() -> host);
  private int viewers = 1;
  private Loc anchor;

  @BeforeEach
  @SuppressWarnings("unchecked")
  void setUp() {
    WorldRef world = mock(WorldRef.class);
    lenient().when(world.uid()).thenReturn(WORLD);
    anchor = CENTER.center(world);
    lenient().when(host.fx(any(Loc.class), any(FxPriority.class), any(FxKind.class), any())).thenAnswer(call -> {
      FxEmitter emitter = mock(FxEmitter.class, RETURNS_SELF);
      lenient().when(emitter.viewerCount()).thenReturn(viewers);
      emitters.add(emitter);
      return emitter;
    });
    lenient().doAnswer(call -> {
      cues.add(call.getArgument(1));
      Consumer<FxEmitter> fallback = call.getArgument(5);
      fallback.accept(host.fx(call.getArgument(0), call.getArgument(2), call.getArgument(3), call.getArgument(4)));
      return null;
    }).when(host).cue(any(Loc.class), any(FxCue.class), any(FxPriority.class), any(FxKind.class), any(), any());
  }

  @Test
  void everySwirlFrameIsOneCueThatFollowsTheVortex() {
    InfusionRitual ritual = ritual(SWIFTNESS, 100);
    for (int tick = 1; tick <= 100; tick++) {
      ritual.advance();
      cues.clear();
      visuals.swirl(anchor, ritual);
      assertThat(cues).as("tick %d", tick).hasSize(1);
      FxCue cue = cues.getFirst();
      double progress = InfusionVortex.progress(tick, 100);
      assertThat(cue.id()).isEqualTo(GolemancyDeclarations.CUE_INFUSION_SWIRL);
      assertThat(cue.args().number("radius", -1D)).as("tick %d", tick).isCloseTo(InfusionVortex.radius(progress), within(EPSILON));
      assertThat(cue.args().number("height", -1D)).as("tick %d", tick).isCloseTo(InfusionVortex.height(progress), within(EPSILON));
      assertThat(cue.args().number("angle", -1D)).as("tick %d", tick).isCloseTo(InfusionVortex.angle(tick, 100), within(EPSILON));
      assertThat(cue.args().color("tint", null)).isEqualTo(InfusionTint.of(GolemRuneType.SWIFTNESS).color());
    }
  }

  @Test
  void theFallbackDrawsNoParticleShapes() {
    InfusionRitual ritual = ritual(SWIFTNESS, 100);
    for (int tick = 1; tick <= 100; tick++) {
      ritual.advance();
      visuals.swirl(anchor, ritual);
    }
    visuals.collide(anchor, InfusionTint.of(GolemRuneType.SWIFTNESS), mock(PlayerRef.class));
    visuals.fizzle(anchor, ritual);
    assertThat(emitters).isNotEmpty();
    for (FxEmitter emitter : emitters) {
      for (Invocation call : mockingDetails(emitter).getInvocations()) {
        assertThat(SHAPES).doesNotContain(call.getMethod().getName());
        if (call.getMethod().getName().equals("particle")) {
          assertThat((int) call.getArgument(1)).isLessThanOrEqualTo(6);
        }
      }
    }
  }

  @Test
  void aSoundSwellRisesInPitchThroughTheSwirl() {
    InfusionRitual ritual = ritual(SWIFTNESS, 240);
    float previous = 0F;
    int swells = 0;
    for (int tick = 1; tick <= 240; tick++) {
      ritual.advance();
      emitters.clear();
      visuals.swirl(anchor, ritual);
      if (InfusionVortex.phase(ritual.progress()) != InfusionVortex.Phase.SWIRL) {
        continue;
      }
      for (Invocation call : calls(emitters.getLast(), "sound")) {
        float pitch = call.getArgument(2);
        assertThat(pitch).as("tick %d", tick).isGreaterThanOrEqualTo(previous);
        previous = pitch;
        swells++;
      }
    }
    assertThat(swells).isGreaterThan(10);
    assertThat(previous).isGreaterThan(1.5F);
  }

  @Test
  void theCollisionAndTheAbortEachPlayTheirCue() {
    InfusionRitual ritual = ritual(SWIFTNESS, 100);
    for (int tick = 0; tick < 50; tick++) {
      ritual.advance();
    }
    visuals.fizzle(anchor, ritual);
    visuals.collide(anchor, InfusionTint.of(GolemRuneType.SWIFTNESS), mock(PlayerRef.class));

    assertThat(cues).extracting(FxCue::id).containsExactly(GolemancyDeclarations.CUE_INFUSION_FIZZLE,
        GolemancyDeclarations.CUE_INFUSION_BURST);
    assertThat(cues.getFirst().args().number("radius", -1D)).isCloseTo(InfusionVortex.radius(ritual.progress()), within(EPSILON));
    boolean lowSound = false;
    for (Invocation call : calls(emitters.getFirst(), "chord")) {
      float first = call.getArgument(2);
      float second = call.getArgument(5);
      lowSound |= first < 1F && second < 1F;
    }
    assertThat(lowSound).isTrue();
  }

  @Test
  void aFrameWithoutViewersEmitsNothing() {
    viewers = 0;
    InfusionRitual ritual = ritual(SWIFTNESS, 100);
    for (int tick = 0; tick < 95; tick++) {
      ritual.advance();
    }

    visuals.swirl(anchor, ritual);

    assertThat(mockingDetails(emitters.getLast()).getInvocations()).extracting(call -> call.getMethod().getName())
        .containsOnly("viewerCount");
  }

  private InfusionRitual ritual(String result, int duration) {
    return new InfusionRitual(mock(PlayerRef.class), CENTER, InfusionTintTest.infusion(result, duration), new EnumMap<>(PlinthSlot.class), 0L);
  }

  private static List<Invocation> calls(Object mock, String method) {
    List<Invocation> found = new ArrayList<>();
    for (Invocation invocation : mockingDetails(mock).getInvocations()) {
      if (invocation.getMethod().getName().equals(method)) {
        found.add(invocation);
      }
    }
    return found;
  }
}
