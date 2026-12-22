package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.mutation.pairs.MobGoals;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.AbilityHitLiving;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Agility leading Excavation, first ability: Earthswim dives into soft ground and erupts where it surfaces. */
class EarthswimTest {
  private static final int Y = SignatureBench.Y;
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private SignatureBench bench;
  private Landshaper landshaper;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillExcavation.class));
    bench.player.inventory().setItem(1, FakeItem.tool("iron_shovel", 250));
    for (int z = -1; z <= 16; z++) {
      for (int x = -2; x <= 2; x++) {
        bench.world.set(x, Y - 1, z, "dirt");
      }
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("agility", "excavation", AbilitySlot.FIRST, level);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
    landshaper = bench.upgrade("excavation", Landshaper.class, 1);
  }

  private FakeLiving zombie(double x, double z) {
    AbilityHitLiving zombie = new AbilityHitLiving(bench.adapt, landshaper, Id.minecraft("zombie"), new Loc(bench.world, x, Y, z));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    zombie.trait(EntityTrait.UNDEAD);
    return bench.world.add(zombie);
  }

  @Test
  void aSlideOnDirtSurfacesSixBlocksAlongTheLookAtLevelOne() {
    learn(1);

    AgilityParents.slide(bench);

    assertThat(bench.player.location().blockZ()).isEqualTo(6);
    assertThat(bench.player.location().blockX()).isZero();
    assertThat(bench.player.hasEffect(StealthFx.hide())).isTrue();
  }

  @Test
  void aHigherLevelSurfacesFarther() {
    learn(3);

    AgilityParents.slide(bench);

    assertThat(bench.player.location().blockZ()).isEqualTo(12);
  }

  @Test
  void theHiddenTimeIsFifteenTicksAndHuntersLoseTheirTarget() {
    learn(1);
    AgilityMob hunter = AgilityMob.at(bench, "zombie", 4.5D, 2.5D);
    hunter.setTarget(bench.player);

    AgilityParents.slide(bench);

    assertThat(bench.player.effect(StealthFx.hide()).durationTicks()).isEqualTo(15);
    assertThat(hunter.target()).isNull();
    assertThat(MobGoals.blinded(hunter)).isTrue();
  }

  @Test
  void thePathStopsAtAPlayerPlacedBlock() {
    learn(1);

    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class)))
          .thenAnswer((org.mockito.invocation.InvocationOnMock call) -> call.<BlockRef>getArgument(0).z() == 4);
      AgilityParents.slide(bench);
    }

    assertThat(bench.player.location().blockZ()).isEqualTo(3);
  }

  @Test
  void thePathStopsAtGroundThatIsNotSoft() {
    learn(3);
    bench.world.set(0, Y - 1, 5, "stone");

    AgilityParents.slide(bench);

    assertThat(bench.player.location().blockZ()).isEqualTo(4);
  }

  @Test
  void aSlideWithoutAShovelStaysPut() {
    learn(1);
    bench.player.inventory().clear(1);

    AgilityParents.slide(bench);

    assertThat(bench.player.location().blockZ()).isZero();
  }

  @Test
  void aClaimBorderRefusesTheExit() {
    learn(1);
    Protector claim = new Claim(3D);
    AdaptApi.protection().register(claim);
    try {
      AgilityParents.slide(bench);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(bench.player.location().blockZ()).isLessThanOrEqualTo(2);
  }

  @Test
  void theEruptionThrowsAndSlowsCreaturesAndWearsTheShovel() {
    learn(1);
    FakeLiving husk = zombie(0.5D, 6.5D);
    FakeLiving far = zombie(0.5D, 12.5D);
    AgilityEffects effects = AgilityEffects.watch(bench);

    AgilityParents.slide(bench);
    bench.advance(2);

    assertThat(husk.health()).isEqualTo(husk.maxHealth() - 3D);
    assertThat(husk.velocity().y()).isGreaterThan(0D);
    assertThat(husk.effect(SLOWNESS).durationTicks()).isEqualTo(60);
    assertThat(husk.effect(SLOWNESS).amplifier()).isEqualTo(1);
    assertThat(far.health()).isEqualTo(far.maxHealth());
    assertThat(bench.player.inventory().item(1).damage()).isEqualTo(4);
    assertThat(effects.cues("earthswim")).hasSizeGreaterThanOrEqualTo(2);
  }

  @Test
  void theEruptionDamageScalesWithTheLevel() {
    learn(3);
    FakeLiving husk = zombie(0.5D, 12.5D);

    AgilityParents.slide(bench);
    bench.advance(2);

    assertThat(husk.health()).isEqualTo(husk.maxHealth() - 7D);
  }

  /** Refuses region and interaction checks past {@code z}, a claim on the burrow's line. */
  private record Claim(double z) implements Protector {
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
      return (check != ProtectionCheck.REGION && check != ProtectionCheck.INTERACT) || location == null
          || location.z() <= z;
    }
  }
}
