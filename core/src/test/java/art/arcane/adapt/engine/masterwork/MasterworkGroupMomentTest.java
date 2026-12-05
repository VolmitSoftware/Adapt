package art.arcane.adapt.engine.masterwork;

import art.arcane.adapt.api.content.MasterworkGroup;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.engine.mutation.sound.SoundStage;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MasterworkGroupMomentTest {
  /** Plays every voice at once and keeps what was played, in order. */
  private static final class Heard implements SoundStage {
    private final List<String> played = new ArrayList<>();

    @Override
    public void sound(Id sound, float volume, float pitch) {
      played.add(sound + "@" + pitch);
    }

    @Override
    public void later(long delayMillis, Runnable task) {
      task.run();
    }
  }

  private static final MasterworkGroup.Voice LOW = new MasterworkGroup.Voice(Sounds.ENTITY_IRON_GOLEM_REPAIR, 0.75F);
  private static final MasterworkGroup.Voice HIGH = new MasterworkGroup.Voice(Sounds.BLOCK_BEACON_POWER_SELECT, 1.33F);

  private static List<String> phrase(MasterworkGroup.Voice voice, boolean complete) {
    Heard heard = new Heard();
    MasterworkGroupMoment.phrase(heard, voice, complete);
    return heard.played;
  }

  @Test
  void aPhraseIsTheGroupsVoiceUnderThreeRisingChimesWithinVanillaPitch() {
    for (MasterworkGroup.Voice voice : List.of(LOW, HIGH)) {
      List<String> played = phrase(voice, false);

      assertThat(played).hasSize(4);
      assertThat(played.getFirst()).startsWith(voice.sound().toString());
      float last = 0F;
      for (String chime : played.subList(1, 4)) {
        assertThat(chime).startsWith(Sounds.BLOCK_NOTE_BLOCK_CHIME.toString());
        float pitch = Float.parseFloat(chime.substring(chime.indexOf('@') + 1));
        assertThat(pitch).isGreaterThan(last).isBetween(0.5F, 2F);
        last = pitch;
      }
    }
  }

  @Test
  void twoVoicesNeverPlayTheSamePhrase() {
    assertThat(phrase(LOW, false)).doesNotContainAnyElementsOf(phrase(HIGH, false));
  }

  @Test
  void aKeyThatWouldLeaveVanillaPitchIsRefused() {
    assertThatThrownBy(() -> new MasterworkGroup.Voice(Sounds.BLOCK_NOTE_BLOCK_CHIME, 1.4F)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new MasterworkGroup.Voice(Sounds.BLOCK_NOTE_BLOCK_CHIME, 0.4F)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void aGroupAtItsTopLevelEndsOnABell() {
    assertThat(phrase(LOW, true)).hasSize(6).anySatisfy((String voice) -> assertThat(voice).startsWith(Sounds.BLOCK_NOTE_BLOCK_BELL.toString()));
    assertThat(phrase(LOW, false)).noneSatisfy((String voice) -> assertThat(voice).startsWith(Sounds.BLOCK_NOTE_BLOCK_BELL.toString()));
  }
}
