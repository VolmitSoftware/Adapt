package art.arcane.adapt.client.protocol;

import java.util.Objects;

/** A designed client screen. */
public sealed interface Route {
  record Skills() implements Route {
  }

  record Skill(String skillId) implements Route {
    public Skill {
      Objects.requireNonNull(skillId, "skillId");
    }
  }

  record Adaptation(String adaptationId) implements Route {
    public Adaptation {
      Objects.requireNonNull(adaptationId, "adaptationId");
    }
  }

  /** The mutation spread led by {@code skillId}; only under {@link ClientProtocol#MUTATE_SPREAD}. */
  record Mutate(String skillId) implements Route {
    public Mutate {
      Objects.requireNonNull(skillId, "skillId");
    }
  }

  /** The skills that can lead a mutation, to pick one; only under {@link ClientProtocol#MUTATE_LEADS}. */
  record MutateLeads() implements Route {
  }

  /** What masterworking {@code skillId} gives; only from version {@link ClientProtocol#MASTERWORK_PAGE_VERSION}. */
  record Masterwork(String skillId) implements Route {
    public Masterwork {
      Objects.requireNonNull(skillId, "skillId");
    }
  }

  /** The guide of {@code skillId}: its index when {@code pageId} is empty, else that page; only under {@link ClientProtocol#GUIDES}. */
  record Guide(String skillId, String pageId) implements Route {
    public Guide {
      Objects.requireNonNull(skillId, "skillId");
      Objects.requireNonNull(pageId, "pageId");
    }
  }
}
