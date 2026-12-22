package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;

/** Collects the Stealth cues and attachments a bench sends, by cue name. */
final class StealthCueLog {
  private StealthCueLog() {
  }

  /** Every cue or attachment named {@code name} sent from now on; the list fills as they are sent. */
  static List<AdaptEffectEvent> cues(SignatureBench bench, String name) {
    Id cue = StealthDeclarations.cue(name);
    List<AdaptEffectEvent> seen = new ArrayList<>();
    bench.adapt.bus().register(new Object(), AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (cue.equals(event.cue())) {
        seen.add(event);
      }
    });
    return seen;
  }
}
