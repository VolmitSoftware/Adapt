package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Rift, first ability: Phase Dash passes a dash through a thin wall. */
class PhaseDashTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillRift.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aDashIntoAThinWallComesOutTheFarSide() {
    learn(1);
    bench.world.set(0, SignatureBench.Y, 2, "stone");
    bench.world.set(0, SignatureBench.Y + 1, 2, "stone");

    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);

    assertThat(bench.player.location().z()).isGreaterThan(2.5D);
  }

  @Test
  void aWallTooThickStopsThePhase() {
    learn(1);
    for (int z = 2; z <= 3; z++) {
      bench.world.set(0, SignatureBench.Y, z, "stone");
      bench.world.set(0, SignatureBench.Y + 1, z, "stone");
    }

    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);

    assertThat(bench.player.location().z()).isEqualTo(0.5D);
  }

  @Test
  void aDashCannotPhaseIntoLandThePlayerMayNotEnter() {
    learn(1);
    bench.world.set(0, SignatureBench.Y, 2, "stone");
    bench.world.set(0, SignatureBench.Y + 1, 2, "stone");
    Protector claim = new Claim(2D);
    AdaptApi.protection().register(claim);
    try {
      AgilityParents.sprintJump(bench);
      AgilityParents.leftClickAir(bench);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(bench.player.location().z()).isLessThan(2D);
  }

  private void learn(int level) {
    bench.ability("agility", "rift", AbilitySlot.FIRST, level);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
  }

  /** Land past {@code edge} along z that the player may not enter. */
  private static final class Claim implements Protector {
    private final double edge;

    private Claim(double edge) {
      this.edge = edge;
    }

    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return check != ProtectionCheck.INTERACT || location == null || Math.abs(location.z()) < edge;
    }
  }
}
