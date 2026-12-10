package art.arcane.adapt.engine.masterwork;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.client.view.CatalogViews;
import art.arcane.adapt.client.view.MasterworkGains;
import art.arcane.adapt.client.view.ViewIcons;
import art.arcane.adapt.engine.adaptation.AdaptationHost;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.world.PlayerAdaptation;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;

/**
 * What masterworking a skill gives a player, read from the skill itself: its perk, its masterwork groups and a row for
 * every adaptation the player learned or that declares a masterwork line. Whatever perk and lines the skill declares
 * are what the row list holds, so the menus that show it need no change when those change.
 */
public final class MasterworkSummary {
  private MasterworkSummary() {
  }

  /** The gains of {@code skill} for the player of {@code data}, as {@link MasterworkGains#of(IconRef, String, int, List, MasterworkGains.Capstone, List)} orders them. */
  public static MasterworkGains of(Skill<?> skill, PlayerData data) {
    PlayerSkillLine line = data.getSkillLineNullable(SkillHost.lineKey(skill));
    List<MasterworkGains.Set> sets = new ArrayList<>(skill.getMasteries().size());
    for (Mastery mastery : Masteries.offered(skill)) {
      List<String> members = new ArrayList<>();
      for (Id member : mastery.members()) {
        members.add(member.toString());
      }
      List<Adaptation<?>> held = Masteries.members(skill, mastery);
      if (!held.isEmpty()) {
        sets.add(new MasterworkGains.Set(mastery.id().toString(), CatalogViews.plain(mastery.label().resolve()),
            ViewIcons.adaptation(held.getFirst()), CatalogViews.plain(Masteries.perk(skill, mastery)), members,
            Masteries.state(Masteries.check(data, skill, mastery)), Masteries.masteryCost()));
      }
    }
    MasterworkGains.Capstone capstone = Masteries.hasCapstone(skill) ? new MasterworkGains.Capstone(
        CatalogViews.plain(Masteries.capstoneText(skill)), Masteries.state(Masteries.checkCapstone(data, skill)), Masteries.capstoneCost())
        : null;
    List<MasterworkGains.Source> sources = new ArrayList<>(skill.getAdaptations().size());
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (!adaptation.isEnabled()) {
        continue;
      }
      String id = adaptation.getId().toString();
      PlayerAdaptation held = line == null ? null : line.getAdaptation(id);
      sources.add(new MasterworkGains.Source(id, CatalogViews.plain(adaptation.getDisplayName()), ViewIcons.adaptation(adaptation),
          held == null ? 0 : Math.max(0, held.getLevel()), adaptation.getMaxLevel(), adaptation.scalesPastMaxLevel(),
          CatalogViews.plain(AdaptationHost.of(adaptation).masterworkText()),
          (int level) -> CatalogViews.statLines(adaptation, level)));
    }
    return MasterworkGains.of(ViewIcons.skill(skill), CatalogViews.plain(SkillHost.of(skill).masterworkPerk()),
        AdaptConfig.get().getMasterwork().getBonusLevels(), sets, capstone, sources);
  }
}
