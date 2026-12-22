package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Excavation, first ability: Dust Cloud throws soil as a Smoke Pellet. */
class DustCloudTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillExcavation.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void withNoGunpowderDirtIsThrownAsABlindingCloud() {
    bench.ability("stealth", "excavation", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("stealth", "excavation", AbilitySlot.FIRST, DustCloud.class)).isNotNull();
    StealthPairMob mob = StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, 2.5D);

    PairTests.throwPellet(bench, "dirt");
    bench.advance(1);

    assertThat(bench.player.inventory().mainHand().amount()).isEqualTo(3);
    assertThat(mob.hasEffect(Id.minecraft("blindness"))).isTrue();
  }

  @Test
  void stoneInHandThrowsNothing() {
    bench.ability("stealth", "excavation", AbilitySlot.FIRST, 3);

    PairTests.throwPellet(bench, "stone");

    assertThat(bench.player.inventory().mainHand().amount()).isEqualTo(4);
  }

  @Test
  void aPlayerWhereFightingIsOffIsNotBlinded() {
    bench.ability("stealth", "excavation", AbilitySlot.FIRST, 3);
    FakePlayer bystander = bench.platform.player("Bystander", 0.5D, SignatureBench.Y, 2.5D);
    StealthPairMob mob = StealthPairMob.at(bench.world, 1.5D, SignatureBench.Y, 2.5D);
    Protector noPvp = new NoPvp();
    AdaptApi.protection().register(noPvp);
    try {
      PairTests.throwPellet(bench, "dirt");
      bench.advance(1);
    } finally {
      AdaptApi.protection().unregister(noPvp);
    }

    assertThat(bystander.hasEffect(Id.minecraft("blindness"))).isFalse();
    assertThat(mob.hasEffect(Id.minecraft("blindness"))).isTrue();
  }

  private static final class NoPvp implements Protector {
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
      return check != ProtectionCheck.PVP;
    }
  }

  @Test
  void aThrownDirtCloudLandsOnceWithTheDirtAndItsBreakSound() {
    bench.ability("stealth", "excavation", AbilitySlot.FIRST, 1);
    List<AdaptEffectEvent> landings = StealthCueLog.cues(bench, "pellet_land");

    PairTests.throwPellet(bench, "dirt");
    bench.advance(1);

    assertThat(landings).singleElement().satisfies((AdaptEffectEvent event) -> {
      assertThat(event.args().id("block", null)).isEqualTo(Id.minecraft("dirt"));
      assertThat(event.args().id("sound", null)).isEqualTo(
          bench.platform.host().items().blockState(Id.minecraft("dirt")).breakSound());
    });
  }

  @Test
  void aGunpowderCloudLandsOnceWithNoBlockOrSound() {
    bench.ability("stealth", "excavation", AbilitySlot.FIRST, 1);
    List<AdaptEffectEvent> landings = StealthCueLog.cues(bench, "pellet_land");

    PairTests.throwPellet(bench, "gunpowder");
    bench.advance(1);

    assertThat(landings).singleElement().satisfies((AdaptEffectEvent event) -> {
      assertThat(event.args().has("block")).isFalse();
      assertThat(event.args().has("sound")).isFalse();
    });
  }
}
