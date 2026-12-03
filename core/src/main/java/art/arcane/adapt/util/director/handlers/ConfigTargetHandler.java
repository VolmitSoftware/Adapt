package art.arcane.adapt.util.director.handlers;

import art.arcane.adapt.util.director.context.AdaptationListingHandler;
import art.arcane.volmlib.util.collection.KList;
import art.arcane.volmlib.util.director.DirectorParameterHandler;
import art.arcane.volmlib.util.director.exceptions.DirectorParsingException;

public class ConfigTargetHandler implements DirectorParameterHandler<AdaptationListingHandler.ConfigTarget> {
  @Override
  public KList<AdaptationListingHandler.ConfigTarget> getPossibilities() {
    return AdaptationListingHandler.getConfigTargets();
  }

  @Override
  public String toString(AdaptationListingHandler.ConfigTarget value) {
    return value.name();
  }

  @Override
  public AdaptationListingHandler.ConfigTarget parse(String in, boolean force) throws DirectorParsingException {
    return new AdaptationListingHandler.ConfigTarget(in);
  }

  @Override
  public boolean supports(Class<?> type) {
    return type.equals(AdaptationListingHandler.ConfigTarget.class);
  }
}
