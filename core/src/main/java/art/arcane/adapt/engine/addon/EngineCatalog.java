package art.arcane.adapt.engine.addon;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationRequirement;
import art.arcane.adapt.api.content.ContentCatalog;
import art.arcane.adapt.api.content.ContentVeto;
import art.arcane.adapt.api.content.Skill;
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

/** The running core's content as the API sees it: built-in content and every addon's alike. */
final class EngineCatalog implements ContentCatalog {
  private final AddonLifecycle addons;
  private volatile LearnableIndex learnable;

  EngineCatalog(AddonLifecycle addons) {
    this.addons = addons;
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
    long revision = registry.getCatalogRevision();
    LearnableIndex current = learnable;
    // During install and replacement, activation hooks see the new skill before the revision advances.
    // Those hooks must see the live catalog and must not publish a half-installed snapshot.
    boolean changing = Thread.holdsLock(registry);
    if (!changing && current != null && current.registry == registry && current.revision == revision) {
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
    LearnableIndex built = new LearnableIndex(registry, revision, List.copyOf(ordered), Map.copyOf(byId));
    if (!changing) {
      learnable = built;
    }
    return built;
  }

  private record LearnableIndex(SkillRegistry registry, long revision, List<Adaptation<?>> ordered,
                                Map<Id, Adaptation<?>> byId) {
  }

  @Override
  public List<CustomItem.Definition<?>> items() {
    Map<Id, CustomItem.Definition<?>> items = new LinkedHashMap<>();
    for (CustomItem.Definition<?> item : addons.registeredItems()) {
      items.putIfAbsent(item.id(), item);
    }
    SkillRegistry registry = addons.registry();
    List<Adaptation<?>> owned = new ArrayList<>();
    if (registry != null) {
      for (Skill<?> skill : registry.getAllSkills()) {
        owned.addAll(SkillHost.ownedAdaptations(skill));
      }
    }
    for (Adaptation<?> adaptation : owned) {
      for (CustomItem.Definition<?> item : adaptation.getItems()) {
        items.putIfAbsent(item.id(), item);
      }
    }
    return List.copyOf(items.values());
  }

  @Override
  public Optional<CustomItem.Definition<?>> item(Id id) {
    for (CustomItem.Definition<?> item : items()) {
      if (item.id().equals(id)) {
        return Optional.of(item);
      }
    }
    return Optional.empty();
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
