package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.content.adaptation.discovery.upgraded.Omniscience;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.engine.fx.ViewerGlowPort;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.viewer.GlowColor;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Discovery, second ability: Whispering Grass outlines creatures that touch plants near you. */
class WhisperingGrassTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private WhisperingGrass grass;
  private RecordingGlow glow;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillDiscovery.class));
    glow = new RecordingGlow();
    AdaptPorts.install(ViewerGlowPort.class, glow);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(ViewerGlowPort.class);
    bench.close();
  }

  @Test
  void aCreatureStandingInTallGrassIsOutlined() {
    learn(1);
    HerbalismMob creeper = mobIn("creeper", 10D, "tall_grass");

    grass.onTick();

    assertThat(glow.viewersOf(creeper)).containsExactly(bench.player.uuid());
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void aCreatureOnBareStoneIsNotOutlined() {
    learn(1);
    HerbalismMob creeper = mobIn("creeper", 10D, "stone");

    grass.onTick();

    assertThat(glow.viewersOf(creeper)).isEmpty();
  }

  @Test
  void leavesAndCropsCountAsPlants() {
    learn(1);
    HerbalismMob canopy = mobIn("spider", 8D, "oak_leaves");
    HerbalismMob field = mobIn("pig", 12D, "wheat");

    grass.onTick();

    assertThat(glow.viewersOf(canopy)).hasSize(1);
    assertThat(glow.viewersOf(field)).hasSize(1);
  }

  @Test
  void theRangeGrowsWithTheLevel() {
    learn(1);
    HerbalismMob far = mobIn("zombie", 40D, "short_grass");
    grass.onTick();
    assertThat(glow.viewersOf(far)).isEmpty();

    bench.close();
    start();
    learn(3);
    far = mobIn("zombie", 40D, "short_grass");
    grass.onTick();

    assertThat(glow.viewersOf(far)).hasSize(1);
  }

  @Test
  void aSneakingPlayerIsOutlinedOnlyFromTheShorterRange() {
    learn(1);
    FakePlayer near = sneaker("Near", 10D);
    FakePlayer far = sneaker("Far", 18D);

    grass.onTick();

    assertThat(glow.viewersOf(near)).hasSize(1);
    assertThat(glow.viewersOf(far)).isEmpty();
  }

  @Test
  void aStandingPlayerIsOutlinedFromTheFullRange() {
    learn(1);
    FakePlayer far = sneaker("Far", 18D);
    far.setSneaking(false);

    grass.onTick();

    assertThat(glow.viewersOf(far)).hasSize(1);
  }

  @Test
  void anInvisibleCreatureShowsOnlyWhileItMoves() {
    learn(1);
    HerbalismMob ghost = mobIn("zombie", 10D, "short_grass");
    ghost.setInvisible(true);

    grass.onTick();
    assertThat(glow.viewersOf(ghost)).isEmpty();

    bench.advance(20);
    ghost.moveTo(ghost.location().add(1D, 0D, 0D));
    bench.world.set(11, SignatureBench.Y, 0, "short_grass");
    grass.onTick();

    assertThat(glow.viewersOf(ghost)).hasSize(1);
  }

  @Test
  void nothingMoreThanTheCapIsOutlined() {
    learn(1);
    grass.getConfig().maxOutlines = 3;
    for (int i = 0; i < 6; i++) {
      mobIn("pig", 4D + i, "short_grass");
    }

    grass.onTick();

    assertThat(glow.outlined()).hasSize(3);
  }

  private void learn(int level) {
    bench.ability("herbalism", "discovery", AbilitySlot.SECOND, level);
    bench.upgrade("discovery", Omniscience.class, 1);
    grass = bench.handler("herbalism", "discovery", AbilitySlot.SECOND, WhisperingGrass.class);
    assertThat(grass).isNotNull();
  }

  private HerbalismMob mobIn(String type, double x, String plant) {
    bench.world.set((int) x, SignatureBench.Y, 0, plant);
    HerbalismMob mob = HerbalismMob.animal(bench.platform, Id.minecraft(type), x + 0.5D, 0.5D);
    if (type.equals("creeper") || type.equals("zombie") || type.equals("spider")) {
      mob.trait(EntityTrait.MONSTER);
    }
    return mob;
  }

  private FakePlayer sneaker(String name, double x) {
    bench.world.set((int) x, SignatureBench.Y, 0, "short_grass");
    FakePlayer other = new FakePlayer(name, new Loc(bench.world, x + 0.5D, SignatureBench.Y, 0.5D));
    bench.world.add(other);
    bench.platform.host().track(other);
    other.setSneaking(true);
    return other;
  }

  private static final class RecordingGlow implements ViewerGlowPort {
    private final Map<UUID, Set<UUID>> viewers = new ConcurrentHashMap<>();

    Set<UUID> viewersOf(EntityRef entity) {
      return viewers.getOrDefault(entity.uuid(), Set.of());
    }

    Set<UUID> outlined() {
      return viewers.keySet();
    }

    @Override
    public boolean isAvailable() {
      return true;
    }

    @Override
    public boolean set(GlowLayer layer, EntityRef entity, PlayerRef viewer, GlowColor color) {
      viewers.computeIfAbsent(entity.uuid(), (UUID id) -> ConcurrentHashMap.newKeySet()).add(viewer.uuid());
      return true;
    }

    @Override
    public boolean unset(GlowLayer layer, EntityRef entity, PlayerRef viewer) {
      viewers.remove(entity.uuid());
      return true;
    }

    @Override
    public boolean unset(GlowLayer layer, UUID targetId, int runtimeEntityId, PlayerRef viewer) {
      viewers.remove(targetId);
      return true;
    }

    @Override
    public void clearLayer(GlowLayer layer) {
      viewers.clear();
    }

    @Override
    public void discardViewer(UUID viewerId) {
    }
  }
}
