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
    public String state(MasterworkGains.State state, int cost) {
      return state.name() + " " + cost;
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
    MasterworkGains gains = new MasterworkGains(ICON, "Windrunner: Falls never hurt", 1, List.of(), null, List.of(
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
    MasterworkGains gains = new MasterworkGains(ICON, "", 1, List.of(), null, List.of(
        row("jump", 1, 2, 3, false, "", List.of()),
        row("roll", 2, 3, 3, true, "", List.of()),
        row("vault", 2, 2, 2, false, "", List.of())));

    List<MasterworkPage.Entry> levels = MasterworkPage.of(gains, WORDS, true, 15).get(0).entries();

    assertThat(levels).extracting(MasterworkPage.Entry::value).containsExactly("2  (1 +1)  Cap 3", "3  (2 +1)  Past max", "No change");
  }

  @Test
  void aPerkWrittenAfterItsNameOpensOnACapital() {
    MasterworkGains gains = new MasterworkGains(ICON, "Bloodrush: each hit you take raises your boons", 0, List.of(), null, List.of());

    MasterworkPage.Entry perk = MasterworkPage.of(gains, WORDS, false, 15).get(0).entries().get(0);

    assertThat(perk.name()).isEqualTo("Bloodrush");
    assertThat(perk.lines()).containsExactly("Each hit you take raises your boons");
  }

  @Test
  void aMasteryIsASectionOfWhatBuysItThenItsMembersAndTheCapstoneFollowsTheMasteries() {
    MasterworkGains gains = new MasterworkGains(ICON, "Windrunner: Falls never hurt", 0,
        List.of(new MasterworkGains.Mastery("agility/leaps", "Leaps", ICON, "Leap farther",
            List.of(new MasterworkGains.Member("dash", "Dash", ICON, 3), new MasterworkGains.Member("jump", "Jump", ICON, 0)),
            MasterworkGains.State.AVAILABLE, 20)),
        new MasterworkGains.Capstone("Falls heal", MasterworkGains.State.MASTERIES, 30), List.of());

    List<MasterworkPage.Section> sections = MasterworkPage.of(gains, WORDS, true, 15);

    assertThat(sections).extracting(MasterworkPage.Section::kind).containsExactly(MasterworkPage.Kind.PERK, MasterworkPage.Kind.MASTERY,
        MasterworkPage.Kind.CAPSTONE, MasterworkPage.Kind.COST, MasterworkPage.Kind.CLOSES);
    assertThat(sections.get(1).entries()).containsExactly(
        new MasterworkPage.Entry("mastery:agility/leaps", ICON, "Leaps", "AVAILABLE 20", List.of("Leap farther"), MasterworkPage.Tone.OFFER, 0),
        new MasterworkPage.Entry("dash", ICON, "Dash", "", List.of(), MasterworkPage.Tone.GAIN, 3),
        new MasterworkPage.Entry("jump", ICON, "Jump", "", List.of(), MasterworkPage.Tone.STILL, 0));
    MasterworkPage.Entry capstone = sections.get(2).entries().get(0);
    assertThat(capstone.id()).isEqualTo(MasterworkPage.CAPSTONE);
    assertThat(capstone.name()).isEqualTo("Windrunner");
    assertThat(capstone.value()).isEqualTo("MASTERIES 30");
    assertThat(capstone.lines()).containsExactly("Falls heal");
    assertThat(capstone.tone()).isEqualTo(MasterworkPage.Tone.STILL);
  }

  @Test
  void aCapstoneWrittenAfterItsOwnNameTakesThatNameOverThePerks() {
    MasterworkGains gains = new MasterworkGains(ICON, "Parry: swing within 0.2s to negate a hit", 0, List.of(),
        new MasterworkGains.Capstone("Perfect Parry: parry timing widens to 0.35s", MasterworkGains.State.AVAILABLE, 30), List.of());

    List<MasterworkPage.Section> sections = MasterworkPage.of(gains, WORDS, true, 15);
    MasterworkPage.Entry perk = sections.get(0).entries().get(0);
    MasterworkPage.Entry capstone = sections.get(1).entries().get(0);

    assertThat(perk.name()).isEqualTo("Parry");
    assertThat(capstone.id()).isEqualTo(MasterworkPage.CAPSTONE);
    assertThat(capstone.name()).isEqualTo("Perfect Parry");
    assertThat(capstone.lines()).containsExactly("Parry timing widens to 0.35s");
  }

  @Test
  void aBoughtMasteryReadsAsGained() {
    MasterworkGains gains = new MasterworkGains(ICON, "", 0,
        List.of(new MasterworkGains.Mastery("agility/leaps", "Leaps", ICON, "", List.of(), MasterworkGains.State.BOUGHT, 20)), null, List.of());

    MasterworkPage.Entry entry = MasterworkPage.of(gains, WORDS, true, 15).get(0).entries().get(0);

    assertThat(entry.tone()).isEqualTo(MasterworkPage.Tone.GAIN);
    assertThat(entry.lines()).isEmpty();
  }

  @Test
  void anEntryIsAMutationEntryWithItsValueOverItsLines() {
    MasterworkPage.Entry entry = new MasterworkPage.Entry("jump", ICON, "Jump", "1 » 2", List.of("Height 2"), MasterworkPage.Tone.GAIN, 2);

    assertThat(entry.token()).isEqualTo(new MutationEntry("jump", ICON, "Jump", "1 » 2\nHeight 2", 2));
  }
}
