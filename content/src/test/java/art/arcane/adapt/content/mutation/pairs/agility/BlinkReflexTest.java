package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Rift, third ability: Blink Reflex blinks you aside when Untouchable dodges a shot. */
class BlinkReflexTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillRift.class));
    AgilityParents.catReflexesAlwaysDodge(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aDodgedShotBlinksYouTwoBlocksAside() {
    learn(1);
    assertThat(bench.handler("agility", "rift", AbilitySlot.THIRD, BlinkReflex.class)).isNotNull();
    bench.player.setSprinting(true);

    assertThat(shoot().isCancelled()).isTrue();

    assertThat(Math.abs(bench.player.location().x() - 0.5D)).isCloseTo(2D, within(1.0E-6D));
  }

  @Test
  void theTopLevelBlinksFourBlocks() {
    learn(3);
    bench.player.setSprinting(true);

    shoot();

    assertThat(Math.abs(bench.player.location().x() - 0.5D)).isCloseTo(4D, within(1.0E-6D));
  }

  @Test
  void aShotThatLandsDoesNotBlink() {
    learn(3);
    bench.player.setSprinting(false);

    assertThat(shoot().isCancelled()).isFalse();

    assertThat(bench.player.location().x()).isEqualTo(0.5D);
  }

  @Test
  void aDodgeNextToAWallDoesNotBlinkThroughIt() {
    learn(3);
    bench.player.setSprinting(true);
    for (int x : new int[]{-1, 1}) {
      bench.world.set(x, SignatureBench.Y, 0, "stone");
      bench.world.set(x, SignatureBench.Y + 1, 0, "stone");
    }

    shoot();

    assertThat(bench.player.location().x()).isEqualTo(0.5D);
  }

  @Test
  void aDodgeDoesNotBlinkIntoLandThePlayerMayNotEnter() {
    learn(3);
    bench.player.setSprinting(true);
    Protector claim = new Claim(1D);
    AdaptApi.protection().register(claim);
    try {
      shoot();
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(bench.player.location().x()).isEqualTo(0.5D);
  }

  private EntityDamageByEntityEvent shoot() {
    FakeLiving skeleton = bench.world.add(new FakeLiving(Id.minecraft("skeleton"), new Loc(bench.world, 0.5D,
        SignatureBench.Y, 10.5D, 0F, 0F)));
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), bench.player.location()));
    arrow.setShooter(skeleton);
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, arrow, skeleton, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY));
  }

  private void learn(int level) {
    bench.ability("agility", "rift", AbilitySlot.THIRD, level);
    AgilityParents.learn(bench, "agility", Untouchable.class, 1);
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
      return check != ProtectionCheck.INTERACT || location == null || Math.abs(location.x()) < edge;
    }
  }
}
