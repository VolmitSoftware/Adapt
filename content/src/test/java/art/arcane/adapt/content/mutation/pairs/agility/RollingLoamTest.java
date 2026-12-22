package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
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
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Agility leading Excavation, second ability: Rolling Loam carries creatures along a slide on soft ground. */
class RollingLoamTest {
  private static final int Y = SignatureBench.Y;
  private static final int RUN_TICKS = 100;
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillExcavation.class));
    bench.player.inventory().setItem(1, FakeItem.tool("iron_shovel", 250));
    floor("dirt");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void floor(String type) {
    for (int z = -1; z <= 30; z++) {
      for (int x = -3; x <= 3; x++) {
        bench.world.set(x, Y - 1, z, type);
      }
    }
  }

  private Landshaper learn(int level) {
    bench.ability("agility", "excavation", AbilitySlot.SECOND, level);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
    return bench.upgrade("excavation", Landshaper.class, 1);
  }

  private FakeLiving husk(Landshaper probe, double x, double z) {
    AbilityHitLiving husk = new AbilityHitLiving(bench.adapt, probe, Id.minecraft("husk"), new Loc(bench.world, x, Y, z));
    husk.trait(EntityTrait.MONSTER);
    husk.trait(EntityTrait.ENEMY);
    husk.trait(EntityTrait.UNDEAD);
    return bench.world.add(husk);
  }

  @Test
  void aSlideOnDirtRollsARidgeThatCarriesACreatureToTheEnd() {
    Landshaper probe = learn(1);
    FakeLiving husk = husk(probe, 0.5D, 2.5D);
    AgilityEffects effects = AgilityEffects.watch(bench);

    AgilityParents.slide(bench);
    bench.advance(RUN_TICKS);

    assertThat(effects.cues("rolling_loam")).isNotEmpty();
    assertThat(husk.health()).isLessThan(husk.maxHealth());
    assertThat(husk.location().z()).isGreaterThan(4D);
    assertThat(husk.effect(SLOWNESS).durationTicks()).isEqualTo(40);
    assertThat(husk.effect(SLOWNESS).amplifier()).isEqualTo(1);
    assertThat(bench.player.inventory().item(1).damage()).isEqualTo(2);
  }

  @Test
  void theCarryAddsDamageForTheDistanceCarried() {
    Landshaper probe = learn(1);
    FakeLiving husk = husk(probe, 0.5D, 1.5D);

    AgilityParents.slide(bench);
    bench.advance(RUN_TICKS);

    double dealt = husk.maxHealth() - husk.health();
    assertThat(dealt).isGreaterThan(3D).isLessThanOrEqualTo(7D);
  }

  @Test
  void aHigherLevelHitsHarderAndSlowsLonger() {
    Landshaper probe = learn(3);
    FakeLiving husk = husk(probe, 0.5D, 1.5D);

    AgilityParents.slide(bench);
    bench.advance(RUN_TICKS);

    assertThat(husk.maxHealth() - husk.health()).isGreaterThanOrEqualTo(7D);
    assertThat(husk.effect(SLOWNESS).durationTicks()).isEqualTo(80);
  }

  @Test
  void aSlideOnStoneDoesNothing() {
    Landshaper probe = learn(1);
    floor("stone");
    FakeLiving husk = husk(probe, 0.5D, 2.5D);

    AgilityParents.slide(bench);
    bench.advance(RUN_TICKS);

    assertThat(husk.health()).isEqualTo(husk.maxHealth());
    assertThat(bench.player.inventory().item(1).damage()).isZero();
  }

  @Test
  void aSlideOnPlacedDirtDoesNothing() {
    Landshaper probe = learn(1);
    FakeLiving husk = husk(probe, 0.5D, 2.5D);

    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class))).thenReturn(true);
      AgilityParents.slide(bench);
      bench.advance(RUN_TICKS);
    }

    assertThat(husk.health()).isEqualTo(husk.maxHealth());
  }

  @Test
  void theRidgeStopsWhereTheGroundStopsBeingSoft() {
    Landshaper probe = learn(1);
    bench.world.set(0, Y - 1, 6, "stone");
    FakeLiving husk = husk(probe, 0.5D, 1.5D);

    AgilityParents.slide(bench);
    bench.advance(RUN_TICKS);

    assertThat(husk.location().z()).isLessThan(7D);
    assertThat(husk.health()).isLessThan(husk.maxHealth());
  }

  @Test
  void aClaimBorderStopsACarriedCreatureAtTheEdge() {
    Landshaper probe = learn(3);
    FakeLiving husk = husk(probe, 0.5D, 1.5D);
    Protector claim = new Claim(7D);
    AdaptApi.protection().register(claim);
    try {
      AgilityParents.slide(bench);
      bench.advance(RUN_TICKS);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(husk.location().z()).isLessThanOrEqualTo(8D);
  }

  @Test
  void aSlideTakesOnlyAsManyCreaturesAsTheCap() {
    Landshaper probe = learn(1);
    List<FakeLiving> husks = new ArrayList<>();
    for (int i = 0; i < 6; i++) {
      husks.add(husk(probe, 0.5D, 1.5D + (i * 0.5D)));
    }

    AgilityParents.slide(bench);
    bench.advance(RUN_TICKS);

    assertThat(husks.stream().filter((FakeLiving husk) -> husk.health() < husk.maxHealth()).count()).isEqualTo(4L);
  }

  @Test
  void theRidgeChangesNoBlocks() {
    Landshaper probe = learn(1);
    husk(probe, 0.5D, 2.5D);

    AgilityParents.slide(bench);
    bench.advance(RUN_TICKS);

    for (int z = 0; z <= 20; z++) {
      assertThat(bench.world.blockAt(0, Y - 1, z).type()).isEqualTo(Id.minecraft("dirt"));
      assertThat(bench.world.blockAt(0, Y, z).isAir()).isTrue();
    }
  }

  @Test
  void aPlayerIsOnlyPushedForHalfTheDamageAndNotSlowed() {
    Landshaper probe = learn(1);
    FakePlayer rival = bench.world.add(new FakePlayer("Rival", new Loc(bench.world, 0.5D, Y, 2.5D)));
    bench.platform.host().track(rival);

    AgilityParents.slide(bench);
    bench.advance(RUN_TICKS);

    assertThat(rival.maxHealth() - rival.health()).isEqualTo(1.5D);
    assertThat(rival.hasEffect(SLOWNESS)).isFalse();
    assertThat(rival.location().z()).isLessThan(6D);
  }

  /** Refuses region and interaction checks past {@code z}, a claim on the slide's line. */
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
