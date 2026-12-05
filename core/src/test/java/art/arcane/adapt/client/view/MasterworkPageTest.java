package art.arcane.adapt.client.view;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MasterworkPageTest {
  private static final IconRef ICON = IconRef.item("minecraft:feather");
  private static final MasterworkPage.Words WORDS = new MasterworkPage.Words() {
    @Override
    public String heading(MasterworkPage.Kind kind, MasterworkGains gains) {
      return kind.name();
    }

    @Override
    public String closes(String id) {
      return "closes " + id;
    }

    @Override
    public String cost(String id) {
      return "cost " + id;
    }

    @Override
    public String noChange() {
      return "No change";
    }

    @Override
    public String cap(String level) {
      return "Cap " + level;
    }

    @Override
    public String pastMax() {
      return "Past max";
    }

    @Override
    public String numeral(int level) {
      return Integer.toString(level);
    }
  };

  private static MasterworkGains.Row row(String id, int from, int to, int cap, boolean pastMax, String text, List<String> stats) {
    return new MasterworkGains.Row(id, id, ICON, from, to, cap, pastMax, text, stats);
  }

  @Test
  void aBonusSkillShowsItsPerkItsLevelsWhatWaitsAndWhatItCloses() {
    MasterworkGains gains = new MasterworkGains(ICON, "Windrunner: Falls never hurt", 1, List.of(), List.of(
        row("jump", 1, 2, 3, false, "", List.of("Height 2")),
        row("roll", 2, 3, 3, true, "Rolls farther", List.of()),
        row("vault", 2, 2, 2, false, "", List.of()),
        row("dash", 0, 0, 3, false, "Dash twice", List.of())));

    List<MasterworkPage.Section> sections = MasterworkPage.of(gains, WORDS, false, 15);

    assertThat(sections).extracting(MasterworkPage.Section::kind).containsExactly(MasterworkPage.Kind.PERK,
        MasterworkPage.Kind.LEVELS, MasterworkPage.Kind.WHEN_LEARNED, MasterworkPage.Kind.COST, MasterworkPage.Kind.CLOSES);
    MasterworkPage.Entry perk = sections.get(0).entries().get(0);
    assertThat(perk.name()).isEqualTo("Windrunner");
    assertThat(perk.lines()).containsExactly("Falls never hurt");
    List<MasterworkPage.Entry> levels = sections.get(1).entries();
    assertThat(levels).extracting(MasterworkPage.Entry::value).containsExactly("1 » 2  Cap 3", "2 » 3  Past max", "No change");
    assertThat(levels).extracting(MasterworkPage.Entry::tone).containsExactly(MasterworkPage.Tone.GAIN, MasterworkPage.Tone.GAIN,
        MasterworkPage.Tone.STILL);
    assertThat(levels.get(0).lines()).containsExactly("Height 2");
    assertThat(levels.get(1).lines()).containsExactly("Rolls farther");
    assertThat(levels.get(0).level()).isEqualTo(2);
    assertThat(sections.get(2).entries()).extracting(MasterworkPage.Entry::id).containsExactly("dash");
    assertThat(sections.get(3).entries()).extracting(MasterworkPage.Entry::name)
        .containsExactly("cost cost_level", "cost cost_knowledge");
    assertThat(sections.get(3).entries()).extracting(MasterworkPage.Entry::value).containsExactly("15", "0");
    assertThat(sections.get(4).entries()).extracting(MasterworkPage.Entry::name)
        .containsExactly("closes no_mutation", "closes permanent");
    assertThat(sections.get(4).entries()).allMatch((MasterworkPage.Entry entry) -> entry.tone() == MasterworkPage.Tone.CLOSED);
  }

  @Test
  void anOwnedMasterworkShowsTheLevelInForceWithTheLevelHeldAndWhatWasAdded() {
    MasterworkGains gains = new MasterworkGains(ICON, "", 1, List.of(), List.of(
        row("jump", 1, 2, 3, false, "", List.of()),
        row("roll", 2, 3, 3, true, "", List.of()),
        row("vault", 2, 2, 2, false, "", List.of())));

    List<MasterworkPage.Entry> levels = MasterworkPage.of(gains, WORDS, true, 15).get(0).entries();

    assertThat(levels).extracting(MasterworkPage.Entry::value).containsExactly("2  (1 +1)  Cap 3", "3  (2 +1)  Past max", "No change");
  }

  @Test
  void aPerkWrittenAfterItsNameOpensOnACapital() {
    MasterworkGains gains = new MasterworkGains(ICON, "Bloodrush: each hit you take raises your boons", 0, List.of(), List.of());

    MasterworkPage.Entry perk = MasterworkPage.of(gains, WORDS, false, 15).get(0).entries().get(0);

    assertThat(perk.name()).isEqualTo("Bloodrush");
    assertThat(perk.lines()).containsExactly("Each hit you take raises your boons");
  }

  @Test
  void groupsComeAfterThePerkWithTheirPerkOverTheirMembers() {
    MasterworkGains gains = new MasterworkGains(ICON, "", 0,
        List.of(new MasterworkGains.Group("Leaps", ICON, "Leap farther", List.of("Dash", "Jump"))), List.of());

    List<MasterworkPage.Section> sections = MasterworkPage.of(gains, WORDS, false, 15);

    assertThat(sections).extracting(MasterworkPage.Section::kind).containsExactly(MasterworkPage.Kind.GROUPS, MasterworkPage.Kind.COST,
        MasterworkPage.Kind.CLOSES);
    assertThat(sections.get(0).entries().get(0).lines()).containsExactly("Leap farther", "Dash, Jump");
  }

  @Test
  void anEntryIsAMutationEntryWithItsValueOverItsLines() {
    MasterworkPage.Entry entry = new MasterworkPage.Entry("jump", ICON, "Jump", "1 » 2", List.of("Height 2"), MasterworkPage.Tone.GAIN, 2);

    assertThat(entry.token()).isEqualTo(new MutationEntry("jump", ICON, "Jump", "1 » 2\nHeight 2", 2));
  }
}
