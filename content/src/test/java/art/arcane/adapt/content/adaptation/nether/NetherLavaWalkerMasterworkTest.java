package art.arcane.adapt.content.adaptation.nether;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.world.Surface;
import art.arcane.adapt.api.world.SurfacePort;
import art.arcane.adapt.api.world.SurfaceSpec;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.Environment;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Masterwork keeps Lava Walker's hunger cost on both paths; its perk is a longer Fire Resistance. */
class NetherLavaWalkerMasterworkTest {
  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");

  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer player;
  private NetherLavaWalker walker;
  private boolean surfaces;

  private void start(boolean solidLava) {
    surfaces = solidLava;
    if (solidLava) {
      AdaptPorts.install(SurfacePort.class, new Surfaces());
    }
    platform = TestPlatform.builder(data).build();
    platform.world().environment(Environment.NETHER, 1L);
    platform.world().set(new BlockPos(0, 60, 0), FakeBlockState.of("lava"));
    player = platform.player("Strider", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillNether.class));
    AdaptPlayer profile = adapt.join(player);
    player.setGameMode(GameMode.SURVIVAL);
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("nether");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation instanceof NetherLavaWalker found) {
        walker = found;
        profile.getData().getSkillLine("nether").setAdaptation(found, 1);
      }
    }
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
    if (surfaces) {
      AdaptPorts.uninstall(SurfacePort.class);
    }
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void aStrideCostsTheConfiguredHungerMasterworkedOrNot(boolean masterworked) {
    start(false);
    if (masterworked) {
      masterwork();
    }
    player.setFoodLevel(20);

    move(0.2D);

    assertThat(player.foodLevel()).isEqualTo(20 - hungerCost());
    assertThat(player.effect(FIRE_RESISTANCE).durationTicks()).isEqualTo(fireResistTicks(masterworked));
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void aSolidLavaStretchCostsTheConfiguredHungerMasterworkedOrNot(boolean masterworked) {
    start(true);
    if (masterworked) {
      masterwork();
    }
    player.setFoodLevel(20);

    for (int moved = 0; moved < walker.getConfig().blocksPerHunger; moved += 4) {
      move(4D);
    }
    platform.scheduler().advance(2);

    assertThat(player.foodLevel()).isEqualTo(20 - hungerCost());
    assertThat(player.effect(FIRE_RESISTANCE).durationTicks()).isEqualTo(fireResistTicks(masterworked));
  }

  private int fireResistTicks(boolean masterworked) {
    return masterworked ? walker.getConfig().masterworkFireResistTicks : walker.getConfig().fireResistTicks;
  }

  private int hungerCost() {
    double percent = walker.getLevelPercent(walker.getActiveLevel(player));
    return Math.max(1, (int) Math.round(walker.getConfig().hungerCostBase - (percent * walker.getConfig().hungerCostFactor)));
  }

  private void masterwork() {
    PlayerProfile owner = AdaptApi.players().require(player);
    owner.skill(SkillNether.ID).setLevel(100);
    owner.masterwork(SkillNether.ID);
    assertThat(walker.masterworked(player)).isTrue();
  }

  private void move(double blocks) {
    adapt.post(new PlayerMoveEvent(player, player.location(), player.location().add(blocks, 0D, 0D)));
  }

  private static final class Surfaces implements SurfacePort {
    private final Map<UUID, Map<Id, Held>> held = new HashMap<>();

    @Override
    public boolean available() {
      return true;
    }

    @Override
    public Optional<Surface> grant(PlayerRef player, SurfaceSpec spec) {
      Held surface = new Held(player.uuid(), spec.key());
      held.computeIfAbsent(player.uuid(), (UUID ignored) -> new HashMap<>()).put(spec.key(), surface);
      return Optional.of(surface);
    }

    @Override
    public Optional<Surface> of(PlayerRef player, Id key) {
      Map<Id, Held> owned = held.get(player.uuid());
      return Optional.ofNullable(owned == null ? null : owned.get(key));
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
