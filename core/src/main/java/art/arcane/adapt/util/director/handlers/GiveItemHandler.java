package art.arcane.adapt.util.director.handlers;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.engine.item.GiveCatalog;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.volmlib.util.collection.KList;
import art.arcane.volmlib.util.director.DirectorParameterHandler;
import art.arcane.volmlib.util.director.exceptions.DirectorParsingException;

import java.util.List;

/** What {@code /adapt give} hands out: an item id, a category or {@code all}; completes all three. */
public class GiveItemHandler implements DirectorParameterHandler<GiveItemHandler.Selection> {
  /** The completions of the registry and catalog revision they were built for, rebuilt when either changes. */
  private static volatile Completions completions = new Completions(null, -1L, List.of());

  @Override
  public KList<Selection> getPossibilities() {
    KList<Selection> possibilities = new KList<>();
    AdaptCore core = AdaptCore.current();
    if (core == null || core.getAdaptServer() == null) {
      return possibilities;
    }
    SkillRegistry registry = core.getAdaptServer().getSkillRegistry();
    long revision = registry.getCatalogRevision();
    Completions current = completions;
    if (current.registry() != registry || current.revision() != revision) {
      current = new Completions(registry, revision, GiveCatalog.completions(GiveCatalog.items(registry)));
      completions = current;
    }
    for (String name : current.names()) {
      possibilities.add(new Selection(name));
    }
    return possibilities;
  }

  @Override
  public String toString(Selection selection) {
    return selection.name();
  }

  @Override
  public Selection parse(String in, boolean force) throws DirectorParsingException {
    return new Selection(in == null ? "" : in.trim());
  }

  @Override
  public boolean supports(Class<?> type) {
    return type.equals(Selection.class);
  }

  /** The text typed for the item. */
  public record Selection(String name) {
  }

  private record Completions(SkillRegistry registry, long revision, List<String> names) {
  }
}
