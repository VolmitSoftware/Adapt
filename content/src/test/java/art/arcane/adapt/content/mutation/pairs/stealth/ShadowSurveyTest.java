package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.fx.ViewerDisplayPort;
import art.arcane.adapt.engine.fx.ViewerGlowPort;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.viewer.GlowColor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Discovery, first ability: Shadow Survey shows chests and spawners while melded. */
class ShadowSurveyTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillDiscovery.class));
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(ViewerDisplayPort.class);
    bench.close();
  }

  @Test
  void meldedYouSeeTheChestsAroundYou() {
    bench.ability("stealth", "discovery", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("stealth", "discovery", AbilitySlot.FIRST, ShadowSurvey.class)).isNotNull();
    RecordingDisplays displays = new RecordingDisplays();
    AdaptPorts.install(ViewerDisplayPort.class, displays);
    bench.world.set(5, SignatureBench.Y, 0, "chest").blockEntity(new BlockPos(5, SignatureBench.Y, 0));
    PairTests.meld(bench);

    PairTests.move(bench, 0D);

    assertThat(displays.shown).contains("cache-5:61:0");
  }

  @Test
  void seenYouSeeNoChests() {
    bench.ability("stealth", "discovery", AbilitySlot.FIRST, 3);
    RecordingDisplays displays = new RecordingDisplays();
    AdaptPorts.install(ViewerDisplayPort.class, displays);
    bench.world.set(5, SignatureBench.Y, 0, "chest").blockEntity(new BlockPos(5, SignatureBench.Y, 0));
    bench.player.setSneaking(true);

    PairTests.move(bench, 0D);

    assertThat(displays.shown).isEmpty();
  }

  @Test
  void dyingWhileMeldedLiftsTheCreatureOutlines() {
    bench.ability("stealth", "discovery", AbilitySlot.FIRST, 2);
    AdaptPorts.install(ViewerDisplayPort.class, new RecordingDisplays());
    RecordingGlow glow = new RecordingGlow();
    AdaptPorts.install(ViewerGlowPort.class, glow);
    try {
      StealthPairMob mob = PairTests.mob(bench);
      PairTests.meld(bench);
      PairTests.move(bench, 0D);
      assertThat(glow.glowing).contains(mob.uuid());

      bench.adapt.post(new PlayerDeathEvent(bench.player, null, null, null, DamageCause.ENTITY_ATTACK, new ArrayList<>(),
          0, false, false, 0, 0, 0));

      assertThat(glow.glowing).isEmpty();
    } finally {
      AdaptPorts.uninstall(ViewerGlowPort.class);
    }
  }

  private static final class RecordingGlow implements ViewerGlowPort {
    private final Set<UUID> glowing = ConcurrentHashMap.newKeySet();

    @Override
    public boolean isAvailable() {
      return true;
    }

    @Override
    public boolean set(GlowLayer layer, EntityRef entity, PlayerRef viewer, GlowColor color) {
      glowing.add(entity.uuid());
      return true;
    }

    @Override
    public boolean unset(GlowLayer layer, EntityRef entity, PlayerRef viewer) {
      glowing.remove(entity.uuid());
      return true;
    }

    @Override
    public boolean unset(GlowLayer layer, UUID targetId, int runtimeEntityId, PlayerRef viewer) {
      glowing.remove(targetId);
      return true;
    }

    @Override
    public void clearLayer(GlowLayer layer) {
      glowing.clear();
    }

    @Override
    public void discardViewer(UUID viewerId) {
    }
  }
}
