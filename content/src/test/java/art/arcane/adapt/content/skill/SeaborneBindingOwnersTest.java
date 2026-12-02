package art.arcane.adapt.content.skill;

import art.arcane.adapt.content.adaptation.seaborrne.SeaborneHydroJet;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneSpeed;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneTidecaller;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SeaborneBindingOwnersTest {
  @Test
  void eachAdaptationKeyListsTheAdaptationsItActivates() {
    assertThat(SeaborneDeclarations.Bindings.HYDRO_JET.ownedBy(SeaborneHydroJet.ID)).isTrue();
    assertThat(SeaborneDeclarations.Bindings.HYDRO_JET.ownedBy(Maelstrom.ID)).isTrue();
    assertThat(SeaborneDeclarations.Bindings.HYDRO_JET.owners()).hasSize(11);
    assertThat(SeaborneDeclarations.Bindings.TIDE_DASH.ownedBy(SeaborneTidecaller.ID)).isTrue();
    assertThat(SeaborneDeclarations.Bindings.DOLPHIN_KICK.ownedBy(SeaborneSpeed.ID)).isTrue();
    assertThat(SeaborneDeclarations.Bindings.MAELSTROM_SURGE.ownedBy(Maelstrom.ID)).isTrue();
  }
}
