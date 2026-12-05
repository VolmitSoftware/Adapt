package art.arcane.adapt.engine.masterwork;

import art.arcane.adapt.AdaptLog;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.MasterworkGroup;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.fx.FxPresets;
import art.arcane.adapt.api.fx.MasterworkCeremony;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.engine.mutation.sound.SoundStage;
import art.arcane.adapt.engine.preference.AestheticEffects;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import java.util.ArrayList;
import java.util.List;

/**
 * The moment a masterwork group gains a level: its members' icons ring the player and rise, over a short phrase of
 * note-block chimes in the group's key with the group's voice under it (see {@link MasterworkGroup.Voice}). A group
 * that reaches its top level also gets the skill's masterwork figure and a bell.
 */
public final class MasterworkGroupMoment {
  private static final float[] PHRASE = {1F, 1.26F, 1.5F};
  private static final long NOTE_MILLIS = 150L;

  private MasterworkGroupMoment() {
  }

  /**
   * Plays the moment when {@code adaptation}, just learned, belongs to a masterwork group {@code data}'s player learns
   * as one; does nothing otherwise. Returns whether it played.
   */
  public static boolean learned(Adaptation<?> adaptation, PlayerRef player, PlayerData data) {
    Skill<?> skill = adaptation.getSkill();
    MasterworkGroup group = skill == null || data == null ? null : MasterworkGroups.activeGroupOf(data, adaptation);
    if (group == null || player == null || !player.isOnline()) {
      return false;
    }
    List<Adaptation<?>> members = MasterworkGroups.members(skill, group);
    boolean complete = MasterworkGroups.level(data, skill, group) >= MasterworkGroups.maxLevel(members);
    ring(skill, members, player);
    if (complete) {
      FxPresets.masterworkBurst(skill, player);
    }
    if (AdaptConfig.get().isProgressionSoundsEnabled() && AestheticEffects.allows(player)) {
      phrase(SoundStage.following(skill, player), group.voice(), complete);
    }
    return true;
  }

  /** The phrase of {@code voice} on {@code stage}: its sound, three rising chimes in its key, and a bell when {@code complete}. */
  static void phrase(SoundStage stage, MasterworkGroup.Voice voice, boolean complete) {
    float key = voice.key();
    stage.sound(voice.sound(), 0.8F, 1F);
    for (int note = 0; note < PHRASE.length; note++) {
      float pitch = Math.min(2F, key * PHRASE[note]);
      if (note == 0) {
        stage.sound(Sounds.BLOCK_NOTE_BLOCK_CHIME, 1F, pitch);
      } else {
        stage.later(note * NOTE_MILLIS, () -> stage.sound(Sounds.BLOCK_NOTE_BLOCK_CHIME, 1F, pitch));
      }
    }
    if (complete) {
      stage.later(PHRASE.length * NOTE_MILLIS, () -> {
        stage.sound(Sounds.BLOCK_NOTE_BLOCK_BELL, 1F, Math.min(2F, key * 2F));
        stage.sound(Sounds.BLOCK_BEACON_ACTIVATE, 0.5F, 1.1F);
      });
    }
  }

  private static void ring(Skill<?> skill, List<Adaptation<?>> members, PlayerRef player) {
    MasterworkCeremony ceremony = AdaptApi.services().find(MasterworkCeremony.class).orElse(null);
    if (ceremony == null) {
      return;
    }
    List<Id> icons = new ArrayList<>(members.size());
    for (Adaptation<?> member : members) {
      icons.add(member.getIcon().item());
    }
    try {
      ceremony.group(skill, icons, player);
    } catch (RuntimeException failure) {
      AdaptLog.error("The masterwork group ring of " + skill.getId() + " failed", failure);
    }
  }
}
