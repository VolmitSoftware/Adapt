package art.arcane.adapt.util.director.handlers;

import art.arcane.adapt.util.director.context.AdaptationListingHandler;
import art.arcane.volmlib.util.collection.KList;
import art.arcane.volmlib.util.director.DirectorParameterHandler;
import art.arcane.volmlib.util.director.exceptions.DirectorParsingException;

public class SkillOrAllHandler implements DirectorParameterHandler<AdaptationListingHandler.SkillOrAll> {
  @Override
  public KList<AdaptationListingHandler.SkillOrAll> getPossibilities() {
    return AdaptationListingHandler.getSkillOrAll();
  }

  @Override
  public String toString(AdaptationListingHandler.SkillOrAll value) {
    return value.name();
  }

  @Override
  public AdaptationListingHandler.SkillOrAll parse(String in, boolean force) throws DirectorParsingException {
    return new AdaptationListingHandler.SkillOrAll(in);
  }

  @Override
  public boolean supports(Class<?> type) {
    return type.equals(AdaptationListingHandler.SkillOrAll.class);
  }
}
