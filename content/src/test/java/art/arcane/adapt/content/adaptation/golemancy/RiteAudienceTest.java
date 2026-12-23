package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.CueClients;
import art.arcane.adapt.testkit.FakeMob;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Who sees the bind's braces and the packing ring: with the cue attached the mod draws them, without it nothing does. */
class RiteAudienceTest {
  private static final Id CORE = Id.minecraft("sea_lantern");
  private static final Id RING = PackLook.RUNE_RING.model(0);
  private static final PackBeats BEATS = PackBeats.channelled(30);

  @TempDir
  Path data;

  private FakePlayer player;
  private TestAdapt adapt;
  private Skill<?> owner;
  private FakeMob golem;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Golemancer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillGolemancy.class));
    adapt.join(player);
    owner = adapt.core().getAdaptServer().getSkillRegistry().getSkill("golemancy");
    golem = FakeMob.at(platform.world(), Id.minecraft("copper_golem"), 2.5D, 61D, 0.5D);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void withoutTheRitualsCueTheBracesAreShownToClientsWithTheModToo() {
    CueClients clients = CueClients.install(adapt, player);
    FakePlayer plain = clients.plain(2.5D, 61D, 2.5D);

    RitualLooks.binding(owner, golem, 40, 2D, false, player);

    assertThat(clients.shown(player)).contains(CORE);
    assertThat(clients.shown(plain)).contains(CORE);
  }

  @Test
  void theRitualsCueKeepsTheBracesFromClientsWithTheMod() {
    CueClients clients = CueClients.install(adapt, player);
    FakePlayer plain = clients.plain(2.5D, 61D, 2.5D);

    RitualLooks.binding(owner, golem, 40, 2D, true, player);

    assertThat(clients.shown(player)).isEmpty();
    assertThat(clients.shown(plain)).contains(CORE);
  }

  @Test
  void beneathAnUnattachedCueTheGroundRingIsShownToAModdedPackHolder() {
    CueClients clients = CueClients.install(adapt, player).pack(player);
    clients.plain(2.5D, 61D, 2.5D);

    StasisRings rings = ring();
    rings.start();
    rings.abort(5);

    assertThat(clients.shown(player)).containsExactly(RING);
    assertThat(clients.cues(player)).doesNotContain(GolemancyDeclarations.CUE_PACK_CHANNEL);
  }

  @Test
  void anAttachedGroundRingIsOnlyDrawnFromItsCue() {
    CueClients clients = CueClients.install(adapt, player).pack(player);

    ring();

    assertThat(clients.shown(player)).isEmpty();
    assertThat(clients.cues(player)).containsExactly(GolemancyDeclarations.CUE_PACK_CHANNEL);
  }

  private StasisRings ring() {
    return StasisRings.ground(owner, golem, golem.location(), player, BEATS, 60, () -> true);
  }
}
