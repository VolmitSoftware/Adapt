package art.arcane.adapt.content.adaptation.architect;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TemporaryBlockJournalTest {
  @Test
  void chunkLocalCoordinatesRoundTripAcrossNegativeWorldHeight() {
    int encoded = TemporaryBlockJournal.encodeBlock(15, 319, 7, -64);

    assertThat(TemporaryBlockJournal.decodeX(encoded)).isEqualTo(15);
    assertThat(TemporaryBlockJournal.decodeZ(encoded)).isEqualTo(7);
    assertThat(TemporaryBlockJournal.decodeY(encoded, -64)).isEqualTo(319);
  }

  @Test
  void encodingMasksCoordinatesToOneChunk() {
    int encoded = TemporaryBlockJournal.encodeBlock(31, 64, 18, -64);

    assertThat(TemporaryBlockJournal.decodeX(encoded)).isEqualTo(15);
    assertThat(TemporaryBlockJournal.decodeZ(encoded)).isEqualTo(2);
    assertThat(TemporaryBlockJournal.decodeY(encoded, -64)).isEqualTo(64);
  }

  @Test
  void aTagRidesAboveThePositionWithoutMovingIt() {
    int encoded = TemporaryBlockJournal.encodeBlock(3, 4000, 9, -64) | (TemporaryBlockJournal.MAX_TAG << 20);

    assertThat(TemporaryBlockJournal.decodeTag(encoded)).isEqualTo(TemporaryBlockJournal.MAX_TAG);
    assertThat(TemporaryBlockJournal.decodeY(encoded, -64)).isEqualTo(4000);
    assertThat(TemporaryBlockJournal.decodeX(encoded)).isEqualTo(3);
  }
}
