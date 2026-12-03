package art.arcane.adapt.engine.item;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptLog;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.AdaptServer;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.platform.entity.PlayerRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * The outcome of using an orb, by the skill keys stored on it. {@code ready} is false when the player's runtime could
 * not take the orb at all, so nothing was tried. The orb is spent only when something was granted.
 */
public record OrbUse(boolean ready, List<String> granted, List<String> skipped) {
  static final OrbUse NOT_READY = new OrbUse(false, List.of(), List.of());

  public OrbUse {
    granted = List.copyOf(granted);
    skipped = List.copyOf(skipped);
  }

  public boolean consumed() {
    return !granted.isEmpty();
  }

  /** The skill's display name, or {@code key} itself when no live skill answers to it. */
  public static String skillName(String key) {
    AdaptCore core = AdaptCore.current();
    AdaptServer server = core == null ? null : core.getAdaptServer();
    SkillRegistry registry = server == null ? null : server.getSkillRegistry();
    Skill<?> skill = registry == null ? null : registry.getSkill(key);
    return skill == null ? key : skill.getDisplayName();
  }

  static <T> OrbUse grant(PlayerRef player, Map<String, T> contents, Predicate<T> usable, Grant<T> grant) {
    AdaptCore core = AdaptCore.current();
    AdaptServer server = core == null ? null : core.getAdaptServer();
    AdaptPlayer adaptPlayer = player == null || server == null ? null : server.getOnlineAdaptPlayer(player.uuid());
    if (adaptPlayer == null || !adaptPlayer.isRuntimeReady() || adaptPlayer.getPlayer() != player) {
      return NOT_READY;
    }
    List<String> granted = new ArrayList<>();
    List<String> skipped = new ArrayList<>();
    if (contents != null) {
      for (Map.Entry<String, T> entry : contents.entrySet()) {
        String key = entry.getKey();
        T amount = entry.getValue();
        try {
          PlayerSkillLine line = amount == null || !usable.test(amount)
              ? null
              : adaptPlayer.getSkillLine(PlayerData.lineKey(key));
          if (line == null) {
            skipped.add(key);
            continue;
          }
          grant.to(adaptPlayer, line, amount);
          granted.add(key);
        } catch (RuntimeException error) {
          AdaptLog.warn("Unable to grant orb entry " + key + " to " + player.uuid());
          AdaptLog.error(error);
          skipped.add(key);
        }
      }
    }
    return new OrbUse(true, granted, skipped);
  }

  @FunctionalInterface
  interface Grant<T> {
    void to(AdaptPlayer player, PlayerSkillLine line, T amount);
  }
}
