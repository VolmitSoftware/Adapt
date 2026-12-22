package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.discovery.SpeciesBank;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Brewing leading Discovery, second ability: Laid Bare shares your Field Notes bonus on what your harmful splash hits. */
class LaidBareTest {
  private static final double BANKED = 0.4D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private final List<Outline> outlines = Collections.synchronizedList(new ArrayList<>());

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillDiscovery.class));
    BrewTestKit.registries(bench.platform);
    AdaptPorts.install(MarkPort.class, new MarkPort() {
      @Override
      public boolean renders(PlayerRef viewer) {
        return true;
      }

      @Override
      public boolean entity(String channel, String key, PlayerRef viewer, EntityRef entity, MarkStyle style, int ticks) {
        outlines.add(new Outline(viewer, entity, ticks));
        return true;
      }
    });
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(MarkPort.class);
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void aStudiedSpeciesTakesTheBankedBonusTimesTheScalePlusTheFlatShare() {
    bench.ability("brewing", "discovery", AbilitySlot.SECOND, 1);
    bench.handler("brewing", "discovery", AbilitySlot.SECOND, LaidBare.class);
    FakeLiving zombie = studiedZombie();

    poison(zombie);

    assertThat(bench.kit.hit(stranger(), zombie, 10D, false).damage()).isCloseTo(marked(10D, 0.1D, 1.5D, zombie), within(1.0E-6D));
  }

  @Test
  void theTopLevelScalesTheBonusUp() {
    bench.ability("brewing", "discovery", AbilitySlot.SECOND, 3);
    FakeLiving zombie = studiedZombie();

    poison(zombie);

    assertThat(bench.kit.hit(stranger(), zombie, 10D, false).damage()).isCloseTo(marked(10D, 0.2D, 2.5D, zombie), within(1.0E-6D));
  }

  @Test
  void everyAttackerGetsTheBonusAndTeammatesSeeTheGlow() {
    bench.ability("brewing", "discovery", AbilitySlot.SECOND, 1);
    FakeLiving zombie = studiedZombie();
    FakePlayer friend = bench.platform.player("Friend", 2.5D, SignatureBench.Y, 0.5D);
    bench.player.addTeammate(friend);

    poison(zombie);

    assertThat(bench.kit.hit(friend, zombie, 10D, false).damage()).isCloseTo(marked(10D, 0.1D, 1.5D, zombie), within(1.0E-6D));
    assertThat(outlines).anySatisfy((Outline outline) -> {
      assertThat(outline.viewer().uuid()).isEqualTo(friend.uuid());
      assertThat(outline.ticks()).isEqualTo(200);
    });
  }

  @Test
  void anUnstudiedSpeciesOnlyGlows() {
    bench.ability("brewing", "discovery", AbilitySlot.SECOND, 3);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);

    poison(zombie);

    assertThat(outlines).anySatisfy((Outline outline) -> assertThat(outline.target().uuid()).isEqualTo(zombie.uuid()));
    assertThat(bench.kit.hit(stranger(), zombie, 10D, false).damage()).isEqualTo(10D);
  }

  @Test
  void aHelpfulSplashMarksNothing() {
    bench.ability("brewing", "discovery", AbilitySlot.SECOND, 3);
    FakeLiving zombie = studiedZombie();

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "swiftness"), zombie.location(), zombie);

    assertThat(outlines).isEmpty();
    assertThat(bench.kit.hit(stranger(), zombie, 10D, false).damage()).isEqualTo(10D);
  }

  @Test
  void alliesAndPetsAreNeverMarked() {
    bench.ability("brewing", "discovery", AbilitySlot.SECOND, 3);
    FakeLiving wolf = BrewTestKit.pet(bench, 3.5D);
    SpeciesNotes.record(PlayerApi.profile(bench.profile), wolf.type(), BANKED, 10D);
    FakePlayer friend = bench.platform.player("Friend", 2.5D, SignatureBench.Y, 0.5D);
    bench.player.addTeammate(friend);

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"), wolf.location(), wolf, friend);

    assertThat(outlines).isEmpty();
  }

  @Test
  void aPlayerHitGlowsForYouAloneAndTakesNoBonus() {
    bench.ability("brewing", "discovery", AbilitySlot.SECOND, 3);
    FakePlayer rival = bench.platform.player("Rival", 3.5D, SignatureBench.Y, 0.5D);
    FakeLiving zombie = studiedZombie();

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"), rival.location(), rival, zombie);

    assertThat(outlines).anySatisfy((Outline outline) -> {
      assertThat(outline.target().uuid()).isEqualTo(rival.uuid());
      assertThat(outline.viewer().uuid()).isEqualTo(bench.player.uuid());
      assertThat(outline.ticks()).isEqualTo(100);
    });
    assertThat(bench.kit.hit(bench.player, rival, 10D, false).damage()).isEqualTo(10D);
  }

  @Test
  void twoThrowsDoNotStackTheBonus() {
    bench.ability("brewing", "discovery", AbilitySlot.SECOND, 1);
    FakeLiving zombie = studiedZombie();

    poison(zombie);
    poison(zombie);

    assertThat(bench.kit.hit(stranger(), zombie, 10D, false).damage()).isCloseTo(marked(10D, 0.1D, 1.5D, zombie), within(1.0E-6D));
  }

  @Test
  void theBonusEndsWithTheMark() {
    bench.ability("brewing", "discovery", AbilitySlot.SECOND, 1);
    FakeLiving zombie = studiedZombie();

    poison(zombie);
    bench.advance(170);

    assertThat(bench.kit.hit(stranger(), zombie, 10D, false).damage()).isEqualTo(10D);
  }

  @Test
  void aStudiedSpeciesTurnsAPageAtTheThrow() {
    bench.ability("brewing", "discovery", AbilitySlot.SECOND, 1);
    FakeLiving zombie = studiedZombie();
    List<AdaptEffectEvent> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.LAID_BARE);

    poison(zombie);

    assertThat(cues).hasSize(1);
    assertThat(cues.getFirst().args().flag("page")).isTrue();
  }

  @Test
  void yourOwnBlowAddsTheMarkOnTopOfYourFieldNotes() {
    bench.ability("brewing", "discovery", AbilitySlot.SECOND, 1);
    FakeLiving zombie = studiedZombie();

    poison(zombie);

    double own = SpeciesBank.bonus(bench.player, zombie.type());
    assertThat(bench.kit.hit(bench.player, zombie, 10D, false).damage()).isCloseTo(marked(10D + own, 0.1D, 1.5D, zombie), within(1.0E-6D));
  }

  /** A player with no Field Notes of their own, so the blow carries only the mark. */
  private FakePlayer stranger() {
    return bench.platform.player("Stranger", 3.5D, SignatureBench.Y, 1.5D);
  }

  private FakeLiving studiedZombie() {
    learnFieldNotes();
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);
    SpeciesNotes.record(PlayerApi.profile(bench.profile), zombie.type(), BANKED, 10D);
    return zombie;
  }

  private void learnFieldNotes() {
    bench.upgrade("discovery", ExplorersLuck.class, 1);
  }

  /** The blow {@code damage} at a level's flat share and scale, from the bank the bench player can draw on. */
  private double marked(double damage, double share, double scale, FakeLiving target) {
    double banked = SpeciesBank.bonus(bench.player, target.type());
    assertThat(banked).isPositive();
    return damage * (1D + share) + banked * scale;
  }

  private void poison(FakeLiving target) {
    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"), target.location(), target);
  }

  private record Outline(PlayerRef viewer, EntityRef target, int ticks) {
  }
}
