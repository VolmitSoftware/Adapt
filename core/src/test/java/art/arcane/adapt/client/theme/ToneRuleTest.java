package art.arcane.adapt.client.theme;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class ToneRuleTest {
  private static final int[] PAPER = {0xF6EDD8, 0xEDE1C6, 0xE6D7B4, 0xDCC9A0, 0xD2BC92};
  private static final int[] INK = {0x2E2216, 0x5A4430};
  private static final int[] CHAT = {0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA, 0x555555, 0x5555FF,
      0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF};

  @Test
  void darkPaperIsAWarmNearBlackNotBlack() {
    for (int paper : PAPER) {
      int dark = ToneRule.dark(paper);
      assertThat(ToneRule.luminance(dark)).as(Integer.toHexString(paper)).isBetween(0.008, 0.06);
      assertThat((dark >> 16 & 0xFF) >= (dark & 0xFF)).as("warm " + Integer.toHexString(dark)).isTrue();
    }
  }

  @Test
  void inkTurnsPaleAndStillReadsOnEveryDarkPaper() {
    for (int ink : INK) {
      for (int paper : PAPER) {
        assertThat(ToneRule.contrast(ToneRule.dark(ink), ToneRule.dark(paper)))
            .as(Integer.toHexString(ink) + " on " + Integer.toHexString(paper)).isGreaterThanOrEqualTo(4.5);
      }
    }
  }

  @Test
  void everySkillInkReadsOnTheLightestDarkPaper() {
    int paper = ToneRule.dark(SkillInk.PAPER);
    for (int colour : CHAT) {
      assertThat(ToneRule.contrast(ToneRule.dark(SkillInk.of(colour)), paper)).as(Integer.toHexString(colour)).isGreaterThanOrEqualTo(4.5);
    }
  }

  @Test
  void artKeepsItsColourAndAlphaIsKept() {
    for (int art : ToneRule.ART) {
      assertThat(ToneRule.dark(0xFF000000 | art)).isEqualTo(0xFF000000 | art);
    }
    assertThat(ToneRule.dark(0x40EDE1C6) >>> 24).isEqualTo(0x40);
  }

  @Test
  void aTintThatWouldVanishOnDarkPaperIsLiftedAndABrightOneKept() {
    int navy = 0xFF23305E;
    int cyan = 0xFF55FFFF;
    assertThat(ToneRule.legible(navy)).isEqualTo(navy);
    try (PageTone.Scope ignored = PageTone.open(PageTone.DARK)) {
      assertThat(ToneRule.contrast(ToneRule.legible(navy), ToneRule.dark(0xF6EDD8))).isGreaterThanOrEqualTo(3.0);
      assertThat(ToneRule.legible(cyan)).isEqualTo(cyan);
    }
  }

  @Test
  void theMirrorKeepsLightnessOrderReversed() {
    for (int index = 1; index < PAPER.length; index++) {
      assertThat(ToneRule.luminance(ToneRule.dark(PAPER[index]))).isGreaterThan(ToneRule.luminance(ToneRule.dark(PAPER[index - 1])));
    }
  }

  @Test
  void aToneOpenedOnAThreadIsThatThreadsAloneAndClosingRestoresIt() throws InterruptedException {
    assertThat(PageTone.current()).isEqualTo(PageTone.LIGHT);
    try (PageTone.Scope ignored = PageTone.open(PageTone.DARK)) {
      assertThat(ToneRule.toned(0xFFEDE1C6)).isEqualTo(ToneRule.dark(0xFFEDE1C6));
      AtomicReference<PageTone> other = new AtomicReference<>();
      Thread thread = new Thread(() -> other.set(PageTone.current()));
      thread.start();
      thread.join();
      assertThat(other.get()).isEqualTo(PageTone.LIGHT);
      assertThat(PageTone.call(PageTone.LIGHT, PageTone::current)).isEqualTo(PageTone.LIGHT);
      assertThat(PageTone.current()).isEqualTo(PageTone.DARK);
    }
    assertThat(PageTone.current()).isEqualTo(PageTone.LIGHT);
    assertThat(ToneRule.toned(0xFFEDE1C6)).isEqualTo(0xFFEDE1C6);
  }

  @Test
  void tonesParseByNameInAnyCase() {
    assertThat(PageTone.parse("dark")).contains(PageTone.DARK);
    assertThat(PageTone.parse(" Light ")).contains(PageTone.LIGHT);
    assertThat(PageTone.parse("dim")).isEmpty();
    assertThat(PageTone.parse(null)).isEmpty();
  }
}
