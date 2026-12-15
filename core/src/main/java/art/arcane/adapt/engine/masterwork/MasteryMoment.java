package art.arcane.adapt.engine.masterwork;

import art.arcane.adapt.AdaptLog;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.fx.FxPresets;
import art.arcane.adapt.api.fx.MasterworkCeremony;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.engine.mutation.sound.SoundStage;
import art.arcane.adapt.engine.preference.AestheticEffects;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import java.util.ArrayList;
import java.util.List;

/**
 * The moment a Mastery is bought: a streak of skill colour rises past the player, over a short phrase of note-block
 * chimes in the Mastery's key with its voice under it (see {@link Mastery.Voice}). The last Mastery of a skill and its
 * capstone also get the skill's masterwork figure and a bell.
 */
public final class MasteryMoment {
  private static final float[] PHRASE = {1F, 1.26F, 1.5F};
  private static final long NOTE_MILLIS = 150L;
  private static final Mastery.Voice CAPSTONE = new Mastery.Voice(Sounds.BLOCK_BEACON_POWER_SELECT, 1F);

  private MasteryMoment() {
  }

  /** Plays the moment of {@code mastery}, just bought; {@code complete} when it was the skill's last one. */
  public static void bought(Skill<?> skill, Mastery mastery, PlayerRef player, boolean complete) {
    if (player == null || !player.isOnline()) {
      return;
    }
    if (!complete) {
      celebrateGroup(skill, mastery.id(), Masteries.members(skill, mastery), player);
    }
    play(skill, mastery.voice(), player, complete);
  }

  /** Plays the moment of the capstone of {@code skill}, just bought. */
  public static void capstone(Skill<?> skill, PlayerRef player) {
    if (player != null && player.isOnline()) {
      play(skill, CAPSTONE, player, true);
    }
  }

  private static void play(Skill<?> skill, Mastery.Voice voice, PlayerRef player, boolean complete) {
    if (complete) {
      FxPresets.masterworkBurst(skill, player);
    }
    if (AdaptConfig.get().isProgressionSoundsEnabled() && AestheticEffects.allows(player)) {
      phrase(SoundStage.following(skill, player), voice, complete);
    }
  }

  /** The phrase of {@code voice} on {@code stage}: its sound, three rising chimes in its key, and a bell when {@code complete}. */
  static void phrase(SoundStage stage, Mastery.Voice voice, boolean complete) {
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

  private static void celebrateGroup(Skill<?> skill, Id mastery, List<Adaptation<?>> members, PlayerRef player) {
    MasterworkCeremony ceremony = AdaptApi.services().find(MasterworkCeremony.class).orElse(null);
    if (ceremony == null) {
      return;
    }
    List<Id> icons = new ArrayList<>(members.size());
    for (Adaptation<?> member : members) {
      icons.add(member.getIcon().item());
    }
    try {
      ceremony.group(skill, mastery, icons, player);
    } catch (RuntimeException failure) {
      AdaptLog.error("The Mastery celebration of " + skill.getId() + " failed", failure);
    }
  }
}
