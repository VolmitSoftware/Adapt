package art.arcane.adapt.engine.masterwork;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.MasterworkGroup;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.client.view.CatalogViews;
import art.arcane.adapt.client.view.MasterworkGains;
import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.engine.adaptation.AdaptationHost;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import java.util.ArrayList;
import java.util.List;

/**
 * What masterworking a skill gives a player, read from the skill itself: its perk, its masterwork groups and a row for
 * every adaptation that gains a level or declares a masterwork line. Whatever perk and lines the skill declares are
 * what the row list holds, so the menus that show it need no change when those change.
 */
public final class MasterworkSummary {
  private MasterworkSummary() {
  }

  /** The gains of {@code skill} for the player of {@code data}, learned adaptations first in the skill's order. */
  public static MasterworkGains of(Skill<?> skill, PlayerData data) {
    PlayerSkillLine line = data.getSkillLineNullable(SkillHost.lineKey(skill));
    List<MasterworkGains.Group> groups = new ArrayList<>(skill.getMasterworkGroups().size());
    for (MasterworkGroup group : skill.getMasterworkGroups()) {
      List<String> members = new ArrayList<>();
      for (Adaptation<?> member : MasterworkGroups.members(skill, group)) {
        members.add(CatalogViews.plain(member.getDisplayName()));
      }
      groups.add(new MasterworkGains.Group(CatalogViews.plain(group.label().resolve()), members));
    }
    int bonus = groups.isEmpty() ? Math.max(0, AdaptConfig.get().getMasterwork().getBonusLevels()) : 0;
    List<MasterworkGains.Row> learned = new ArrayList<>();
    List<MasterworkGains.Row> unlearned = new ArrayList<>();
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      String id = adaptation.getId().toString();
      int level = line == null ? 0 : Math.max(0, line.getAdaptationLevel(id));
      int raised = level <= 0 ? 0
          : adaptation.scalesPastMaxLevel() ? bonus : Math.max(0, Math.min(bonus, adaptation.getMaxLevel() - level));
      String text = CatalogViews.plain(AdaptationHost.of(adaptation).masterworkText());
      if (text.isEmpty() && raised == 0) {
        continue;
      }
      (level > 0 ? learned : unlearned).add(new MasterworkGains.Row(id, CatalogViews.plain(adaptation.getDisplayName()), level,
          level + raised, level + raised > adaptation.getMaxLevel(), text));
    }
    learned.addAll(unlearned);
    return new MasterworkGains(CatalogViews.plain(SkillHost.of(skill).masterworkPerk()), groups, learned);
  }
}
