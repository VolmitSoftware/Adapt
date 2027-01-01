package art.arcane.adapt.engine.addon;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationRequirement;
import art.arcane.adapt.api.content.ContentCatalog;
import art.arcane.adapt.api.content.ContentVeto;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.internal.ItemRegistrations;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.engine.mutation.MutatedSkill;
import art.arcane.adapt.engine.mutation.engine.MutationAdaptation;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/** The running core's content as the API sees it: built-in content and every addon's alike. */
final class EngineCatalog implements ContentCatalog {
  private final AddonLifecycle addons;
  private final AtomicReference<LearnableIndex> learnable = new AtomicReference<>();
  private final AtomicReference<ItemIndex> items = new AtomicReference<>();

  EngineCatalog(AddonLifecycle addons) {
    this.addons = addons;
  }

  /** Lets go of the indexed content, so a removed addon is not held until the next lookup. */
  void forget() {
    learnable.set(null);
    items.set(null);
  }

  @Override
  public long revision() {
    SkillRegistry registry = addons.registry();
    return registry == null ? 0L : registry.getCatalogRevision();
  }

  @Override
  public Optional<Skill<?>> skill(Id id) {
    SkillRegistry registry = addons.registry();
    return registry == null ? Optional.empty() : Optional.ofNullable(registry.getAnySkill(id));
  }

  @Override
  public List<Skill<?>> skills() {
    SkillRegistry registry = addons.registry();
    List<Skill<?>> found = new ArrayList<>();
    if (registry != null) {
      found.addAll(registry.getAllSkills());
    }
    return List.copyOf(found);
  }

  @Override
  public Optional<Adaptation<?>> adaptation(Id id) {
    SkillRegistry registry = addons.registry();
    if (registry == null || id == null) {
      return Optional.empty();
    }
    Adaptation<?> found = learnable(registry).byId.get(id);
    return Optional.ofNullable(found == null ? registry.getAdaptation(id) : found);
  }

  @Override
  public List<Adaptation<?>> adaptations() {
    SkillRegistry registry = addons.registry();
    return registry == null ? List.of() : learnable(registry).ordered;
  }

  // The registry's runtime index omits disabled skills and includes upgrades. Catalog lookups must
  // search the learnable list first, including disabled skills, in the same order as adaptations().
  private LearnableIndex learnable(SkillRegistry registry) {
    long registrations = ItemRegistrations.revision();
    long revision = registry.getCatalogRevision();
    LearnableIndex current = learnable.get();
    // During install and replacement, activation hooks see the new skill before the revision advances.
    // Those hooks must see the live catalog and must not publish a half-installed snapshot.
    boolean changing = Thread.holdsLock(registry);
    if (!changing && current != null && current.registry == registry && current.revision == revision
        && current.registrations == registrations) {
      return current;
    }
    List<Adaptation<?>> ordered = new ArrayList<>();
    Map<Id, Adaptation<?>> byId = new HashMap<>();
    for (Skill<?> skill : registry.getAllSkills()) {
      for (Adaptation<?> adaptation : skill.getAdaptations()) {
        ordered.add(adaptation);
        byId.putIfAbsent(adaptation.getId(), adaptation);
      }
    }
    LearnableIndex built = new LearnableIndex(registry, revision, registrations, List.copyOf(ordered),
        Map.copyOf(byId));
    if (!changing) {
      learnable.set(built);
      // A change that cleared the index just before this set would otherwise leave removed content in it.
      if (!isCurrent(registry, revision, registrations)) {
        learnable.compareAndSet(built, null);
      }
    }
    return built;
  }

  // A skill that is swapped in and then fails to activate raises the registrations but not the revision.
  private boolean isCurrent(SkillRegistry registry, long revision, long registrations) {
    return addons.registry() == registry && registry.getCatalogRevision() == revision
        && ItemRegistrations.revision() == registrations;
  }

  private record LearnableIndex(SkillRegistry registry, long revision, long registrations,
                                List<Adaptation<?>> ordered, Map<Id, Adaptation<?>> byId) {
  }

  @Override
  public List<CustomItem.Definition<?>> items() {
    return itemIndex().ordered;
  }

  @Override
  public Optional<CustomItem.Definition<?>> item(Id id) {
    return id == null ? Optional.empty() : Optional.ofNullable(itemIndex().byId.get(id));
  }

  private ItemIndex itemIndex() {
    long registrations = ItemRegistrations.revision();
    List<CustomItem.Definition<?>> registered = addons.registeredItems();
    SkillRegistry registry = addons.registry();
    if (registry == null) {
      return ItemIndex.build(null, 0L, registrations, registered);
    }
    long revision = registry.getCatalogRevision();
    // As in learnable(): a thread inside a registry change reads the live content and keeps nothing.
    boolean changing = Thread.holdsLock(registry);
    ItemIndex current = items.get();
    if (!changing && current != null && current.covers(registry, revision, registrations, registered)) {
      return current;
    }
    ItemIndex built = ItemIndex.build(registry, revision, registrations, registered);
    if (!changing) {
      items.set(built);
      if (!isCurrent(registry, revision, registrations) || addons.registeredItems() != registered) {
        items.compareAndSet(built, null);
      }
    }
    return built;
  }

  /** Every custom item, the first definition of an id winning, and the state it was read from. */
  private record ItemIndex(SkillRegistry registry, long revision, long registrations,
                           List<CustomItem.Definition<?>> registered, List<CustomItem.Definition<?>> ordered,
                           Map<Id, CustomItem.Definition<?>> byId) {
    private static ItemIndex build(SkillRegistry registry, long revision, long registrations,
                                   List<CustomItem.Definition<?>> registered) {
      Map<Id, CustomItem.Definition<?>> byId = new LinkedHashMap<>();
      for (CustomItem.Definition<?> item : registered) {
        byId.putIfAbsent(item.id(), item);
      }
      List<Skill<?>> skills = registry == null ? List.of() : registry.getAllSkills();
      for (Skill<?> skill : skills) {
        for (Adaptation<?> adaptation : SkillHost.ownedAdaptations(skill)) {
          for (CustomItem.Definition<?> item : adaptation.getItems()) {
            byId.putIfAbsent(item.id(), item);
          }
        }
      }
      return new ItemIndex(registry, revision, registrations, registered, List.copyOf(byId.values()),
          Map.copyOf(byId));
    }

    private boolean covers(SkillRegistry registry, long revision, long registrations,
                           List<CustomItem.Definition<?>> registered) {
      return this.registry == registry && this.revision == revision && this.registrations == registrations
          && this.registered == registered;
    }
  }

  @Override
  public Optional<String> owner(Id id) {
    SkillRegistry registry = addons.registry();
    return registry == null ? Optional.empty() : registry.ownerOf(id);
  }

  @Override
  public Optional<Adaptation<?>> mutated(MutationSlot slot) {
    SkillRegistry registry = addons.registry();
    MutatedSkill skill = registry == null ? null : registry.getMutatedSkill(slot.pair());
    MutationAdaptation held = skill == null ? null : skill.getMutationAdaptation(slot.ability());
    if (held == null) {
      return Optional.empty();
    }
    return Optional.of(held.getSignature());
  }

  @Override
  public Optional<AdaptationRequirement> recipeUnlock(Id recipe) {
    SkillRegistry registry = addons.registry();
    Adaptation<?> adaptation = registry == null ? null : registry.getRequiredAdaptation(recipe);
    return adaptation == null ? Optional.empty()
        : Optional.of(new AdaptationRequirement(adaptation.getId(), registry.getRequiredRecipeLevel(recipe)));
  }

  @Override
  public List<Signature<?>> signatures() {
    SkillRegistry registry = addons.registry();
    if (registry == null) {
      return List.of();
    }
    List<Signature<?>> signatures = new ArrayList<>();
    for (MutatedSkill mutated : registry.getBuiltMutatedSkills()) {
      signatures.addAll(mutated.getSignatures());
    }
    return List.copyOf(signatures);
  }

  @Override
  public List<ContentVeto> vetoes() {
    return addons.vetoes();
  }

}
