package art.arcane.adapt.content.adaptation.nether;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.world.Surface;
import art.arcane.adapt.api.world.SurfacePort;
import art.arcane.adapt.api.world.SurfaceSpec;
import art.arcane.adapt.content.adaptation.nether.upgraded.Hellwalker;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.engine.preference.PlayerPreferences;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.Environment;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;

/** Lava Walker and Hellwalker each hold their own lava surface, so one never ends the other's. */
class NetherLavaWalkSurfaceTest {
  @TempDir
  Path data;

  private TestAdapt adapt;
  private FakePlayer player;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    AdaptPorts.install(SurfacePort.class, new Surfaces());
    TestPlatform platform = TestPlatform.builder(data).build();
    platform.world().environment(Environment.NETHER, 1L);
    player = platform.player("Strider", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillNether.class, SkillStealth.class));
    profile = adapt.join(player);
    player.setGameMode(GameMode.SURVIVAL);
  }

  @AfterEach
  void stop() {
    adapt.close();
    AdaptPorts.uninstall(SurfacePort.class);
  }

  @Test
  void hellwalkerSaysSoWhenLavaHurtsForWantOfFood() {
    learnHellwalker();
    player.setFoodLevel(0);

    EntityDamageEvent burn = adapt.post(new EntityDamageEvent(player, DamageCause.LAVA, Id.minecraft("lava"), 4D,
        FinalDamage.IDENTITY));

    assertThat(burn.isCancelled()).isFalse();
    assertThat(player.actionBars()).hasSize(1);
  }

  @Test
  void lavaWalkerLeavesHellwalkersSurfaceStanding() {
    learnHellwalker();
    assertThat(NetherLavaWalk.hold(player, Hellwalker.SURFACE, true)).isTrue();

    adapt.post(new PlayerMoveEvent(player, player.location(), player.location().add(0.5D, 0D, 0D)));

    assertThat(SurfacePort.current().of(player, Hellwalker.SURFACE).map(Surface::active)).contains(true);
  }

  @Test
  void endingOneSurfaceKeepsTheOther() {
    NetherLavaWalk.hold(player, Hellwalker.SURFACE, true);
    NetherLavaWalk.hold(player, NetherLavaWalker.SURFACE, true);

    NetherLavaWalk.hold(player, NetherLavaWalker.SURFACE, false);

    assertThat(SurfacePort.current().of(player, NetherLavaWalker.SURFACE)).isEmpty();
    assertThat(SurfacePort.current().of(player, Hellwalker.SURFACE).map(Surface::active)).contains(true);
  }

  @Test
  void hellwalkerEndsItsSurfaceOnceUnlearned() {
    Hellwalker hellwalker = learnHellwalker();
    assertThat(NetherLavaWalk.hold(player, Hellwalker.SURFACE, true)).isTrue();

    profile.getData().getSkillLine("nether").setAdaptation(hellwalker, 0);
    adapt.post(new PlayerMoveEvent(player, player.location(), player.location().add(0.5D, 0D, 0D)));

    assertThat(SurfacePort.current().of(player, Hellwalker.SURFACE)).isEmpty();
  }

  @Test
  void hellwalkerEndsItsSurfaceWhenSwitchedOff() {
    Hellwalker hellwalker = learnHellwalker();
    assertThat(NetherLavaWalk.hold(player, Hellwalker.SURFACE, true)).isTrue();

    assertThat(PlayerPreferences.set(hellwalker, profile, CommonPreferences.ENABLED, CommonPreferences.Toggle.OFF))
        .isTrue();
    adapt.post(new PlayerMoveEvent(player, player.location(), player.location().add(0.5D, 0D, 0D)));

    assertThat(SurfacePort.current().of(player, Hellwalker.SURFACE)).isEmpty();
  }

  private Hellwalker learnHellwalker() {
    SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
    profile.getData().setMasterXp(1_000_000D);
    for (String skill : List.of("nether", "stealth")) {
      PlayerSkillLine line = profile.getData().getSkillLine(skill);
      line.setXp(XP.getXpForLevel(20) + 1D);
      line.settleWithoutRewards();
    }
    assertThat(SkillMutations.mutate(profile.getData(), registry.getSkill("nether"), registry.getSkill("stealth"), "Strider"))
        .isEqualTo(SkillMutations.Result.MUTATED);
    Hellwalker hellwalker = SkillHost.of(registry.getSkill("nether")).getUpgrades().stream()
        .filter(Hellwalker.class::isInstance).map(Hellwalker.class::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("nether").setAdaptation(hellwalker, 3);
    return hellwalker;
  }

  private static final class Surfaces implements SurfacePort {
    private final Map<UUID, Map<Id, Held>> held = new ConcurrentHashMap<>();

    @Override
    public boolean available() {
      return true;
    }

    @Override
    public Optional<Surface> grant(PlayerRef player, SurfaceSpec spec) {
      Held surface = new Held(player.uuid(), spec.key());
      held.computeIfAbsent(player.uuid(), (UUID ignored) -> new ConcurrentHashMap<>()).put(spec.key(), surface);
      return Optional.of(surface);
    }

    @Override
    public Optional<Surface> of(PlayerRef player, Id key) {
      Map<Id, Held> surfaces = held.get(player.uuid());
      return Optional.ofNullable(surfaces == null ? null : surfaces.get(key));
    }

    private final class Held implements Surface {
      private final UUID player;
      private final Id key;
      private boolean active = true;

      private Held(UUID player, Id key) {
        this.player = player;
        this.key = key;
      }

      @Override
      public Id key() {
        return key;
      }

      @Override
      public boolean active() {
        return active;
      }

      @Override
      public void add(BlockPos cell) {
      }

      @Override
      public void remove(BlockPos cell) {
      }

      @Override
      public void end() {
        active = false;
        held.get(player).remove(key, this);
      }
    }
  }
}
