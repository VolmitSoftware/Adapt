package art.arcane.adapt.engine.masterwork;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.addon.AdaptAddon;
import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.content.SkillConfig;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.player.LearnOptions;
import art.arcane.adapt.api.player.LearnResult;
import art.arcane.adapt.api.player.MasterworkResult;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.client.protocol.ClientProtocol;
import art.arcane.adapt.client.protocol.HudGlyph;
import art.arcane.adapt.client.protocol.ServerFrame;
import art.arcane.adapt.client.server.hud.AbilityGlyphs;
import art.arcane.adapt.client.server.hud.ClientHud;
import art.arcane.adapt.client.server.hud.RecordingHudLink;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** An addon's skill gets the same masterwork hooks as a built-in one. */
class MasterworkHooksTest {
  static final Id FORGE = Id.of("forge", "forge");
  static final Id HAMMER = Id.of("forge", "forge/hammer");

  @TempDir
  Path data;

  private TestAdapt adapt;
  private FakePlayer player;
  private PlayerProfile profile;
  private ForgeSkill skill;
  private Hammer hammer;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Smith", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, new ForgeAddon());
    adapt.join(player);
    profile = AdaptApi.players().require(player);
    skill = (ForgeSkill) AdaptApi.content().skill(FORGE).orElseThrow();
    hammer = (Hammer) AdaptApi.content().adaptation(HAMMER).orElseThrow();
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void theSkillAndEveryAdaptationHearTheChangeAndReadIt() {
    profile.skill(FORGE).setLevel(20);
    assertThat(skill.masterworked(player)).isFalse();
    assertThat(hammer.masterworked(player)).isFalse();

    assertThat(profile.masterwork(FORGE).status()).isEqualTo(MasterworkResult.Status.MASTERWORKED);

    assertThat(skill.changes).containsExactly(true);
    assertThat(hammer.changes).containsExactly(true);
    assertThat(hammer.seenDuringCallback).containsExactly(true);
    assertThat(skill.masterworked(player)).isTrue();
    assertThat(hammer.masterworked(player)).isTrue();

    assertThat(profile.unmasterwork(FORGE).succeeded()).isTrue();

    assertThat(skill.changes).containsExactly(true, false);
    assertThat(hammer.changes).containsExactly(true, false);
    assertThat(hammer.masterworked(player)).isFalse();
  }

  @Test
  void undoingAMasterworkTakesThePerksGlyphsOffTheHud() {
    profile.skill(FORGE).setLevel(20);
    profile.masterwork(FORGE);
    RecordingHudLink link = new RecordingHudLink();
    ClientHud.install(link);
    try {
      link.grant(player.uuid(), ClientProtocol.HUD);
      assertThat(AbilityGlyphs.perkCooldown(player.uuid(), skill, System.currentTimeMillis(), 60_000L)).isTrue();
      assertThat(AbilityGlyphs.perkStored(player.uuid(), skill, 2, 3)).isTrue();
      int shown = link.frames().size();

      assertThat(profile.unmasterwork(FORGE).succeeded()).isTrue();

      List<String> cleared = new ArrayList<>();
      for (ServerFrame frame : link.frames().subList(shown, link.frames().size())) {
        if (frame instanceof ServerFrame.HudClear clear) {
          cleared.add(clear.purpose());
        }
      }
      assertThat(cleared).anyMatch((String purpose) -> purpose.endsWith(AbilityGlyphs.perkPurpose(skill, HudGlyph.COOLDOWN)))
          .anyMatch((String purpose) -> purpose.endsWith(AbilityGlyphs.perkPurpose(skill, HudGlyph.DURATION)));
      int sent = link.frames().size();
      AbilityGlyphs.replay(player.uuid());
      assertThat(link.frames()).hasSize(sent);
    } finally {
      ClientHud.uninstall();
    }
  }

  @Test
  void theBonusRaisesTheActiveLevelPastTheMaxWhileTheLearnedLevelStays() {
    profile.skill(FORGE).setLevel(20);
    assertThat(profile.learn(HAMMER, 1, LearnOptions.forced().quietly()).status()).isEqualTo(LearnResult.Status.LEARNED);
    profile.masterwork(FORGE);

    assertThat(hammer.getLevel(player)).isEqualTo(1);
    assertThat(hammer.getActiveLevel(player)).isEqualTo(2);

    assertThat(profile.learn(HAMMER, 2, LearnOptions.forced().quietly()).status()).isEqualTo(LearnResult.Status.LEARNED);
    assertThat(hammer.getLevel(player)).isEqualTo(2);
    assertThat(hammer.getActiveLevel(player)).isEqualTo(3);
  }

  @Test
  void theMasterworkTitleFallsBackToTheName() {
    assertThat(SkillHost.of(skill).masterworkTitle()).isEqualTo(skill.getLocalizedName());
    assertThat(SkillHost.of(skill).masterworkPerk()).isEmpty();
  }

  static final class ForgeAddon implements AdaptAddon {
    @Override
    public String namespace() {
      return "forge";
    }

    @Override
    public void register(ContentRegistrar registrar) {
      registrar.skill(FORGE, ForgeSkill::new);
    }
  }

  public static final class ForgeSkill extends SimpleSkill<ForgeSkill.Config> {
    private final List<Boolean> changes = new ArrayList<>();

    public ForgeSkill() {
      super(FORGE);
      registerConfiguration(Config.class);
      setColor(Rgb.of(0x8F5A3F));
      setIcon(Id.minecraft("anvil"));
      registerAdaptation(HAMMER, Hammer::new);
    }

    @Override
    public void onMasterworkChanged(PlayerRef player, boolean masterworked) {
      changes.add(masterworked);
    }

    public static final class Config extends SkillConfig {
    }
  }

  public static final class Hammer extends SimpleAdaptation<Hammer.Config> {
    private final List<Boolean> changes = new ArrayList<>();
    private final List<Boolean> seenDuringCallback = new ArrayList<>();

    public Hammer() {
      super(HAMMER);
      registerConfiguration(Config.class);
    }

    @Override
    public void onMasterworkChanged(PlayerRef player, boolean masterworked) {
      changes.add(masterworked);
      if (masterworked) {
        seenDuringCallback.add(masterworked(player));
      }
    }

    @Override
    public void addStats(int level, StatLines lines) {
    }

    public static final class Config extends AdaptationConfig {
      public Config() {
        maxLevel = 2;
      }
    }
  }
}
