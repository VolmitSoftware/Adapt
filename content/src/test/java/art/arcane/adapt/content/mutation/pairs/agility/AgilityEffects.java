package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.RecordingFx;

import java.util.ArrayList;
import java.util.List;

/** Records the cues and attachments an agility test sends, by cue path under {@code agility/}. */
final class AgilityEffects {
  private final List<AdaptEffectEvent> events = new ArrayList<>();

  private AgilityEffects() {
  }

  static AgilityEffects watch(SignatureBench bench) {
    AgilityEffects effects = new AgilityEffects();
    bench.adapt.bus().register(effects, AdaptEffectEvent.class, effects.events::add);
    return effects;
  }

  List<AdaptEffectEvent> cues(String path) {
    return of(AdaptEffectEvent.Type.CUE, path);
  }

  List<AdaptEffectEvent> attached(String path) {
    return of(AdaptEffectEvent.Type.ATTACH, path);
  }

  /** The shared looks sent, such as a shell or a wave. */
  List<AdaptEffectEvent> looks(Id look) {
    return of(AdaptEffectEvent.Type.CUE, look);
  }

  private List<AdaptEffectEvent> of(AdaptEffectEvent.Type type, String path) {
    return of(type, Id.adapt("agility/" + path));
  }

  private List<AdaptEffectEvent> of(AdaptEffectEvent.Type type, Id cue) {
    return events.stream().filter((AdaptEffectEvent event) -> event.type() == type && cue.equals(event.cue())).toList();
  }

  /** Recorded particles of block crack, any block, in bursts of {@code count}. */
  static long blockCracks(SignatureBench bench, int count) {
    return bench.platform.fx().particles().stream().filter((RecordingFx.Particle particle) ->
        particle.spec().type().equals(Id.minecraft("block")) && particle.count() == count).count();
  }
}
