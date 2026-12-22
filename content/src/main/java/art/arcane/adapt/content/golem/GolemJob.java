package art.arcane.adapt.content.golem;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

/** A work plan a pair hands to a bound golem. It runs as the owner, so every block it changes goes through the owner's protection checks. */
public interface GolemJob {
  /** The kind registered with {@link GolemancyRuntime#jobKind}; it reloads this plan after the golem unloads. */
  Id kind();

  /** The plan as text, saved with the golem and handed back to the kind's loader. */
  String save();

  /** One scheduled step with the golem on its own thread; true when the plan is finished and should be forgotten. */
  boolean step(GolemHandle golem, PlayerRef owner);
}
