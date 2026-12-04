package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryHippo;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.adaptation.nether.NetherGhastWard;
import art.arcane.adapt.content.adaptation.nether.NetherMagmaSkin;
import art.arcane.adapt.content.adaptation.nether.upgraded.Brimstone;
import art.arcane.adapt.content.skill.SkillHerbalism;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class NetherKitLentLevelTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillHerbalism.class, "herbalism");
    nether.learn(AbilitySlot.THIRD, 1, LeechFeast.class);
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aTopLevelBrimstoneLendsMagmaSkinItsTopLevel() {
    Brimstone brimstone = nether.bench.upgrade("nether", Brimstone.class, 1);
    nether.bench.upgrade("nether", Brimstone.class, brimstone.getMaxLevel());
    NetherMagmaSkin magma = (NetherMagmaSkin) AdaptApi.content().adaptation(NetherMagmaSkin.ID).orElseThrow();

    assertThat(NetherKit.magmaBonus(nether.bench.player)).isEqualTo(magma.getBonusDamage(magma.getMaxLevel()));
    assertThat(NetherKit.magmaFireTicks(nether.bench.player)).isEqualTo(magma.getBonusFireTicks(magma.getMaxLevel()));
  }

  @Test
  void aTopLevelBrimstoneLendsGhastWardItsTopLevel() {
    Brimstone brimstone = nether.bench.upgrade("nether", Brimstone.class, 1);
    nether.bench.upgrade("nether", Brimstone.class, brimstone.getMaxLevel());
    NetherGhastWard ward = (NetherGhastWard) AdaptApi.content().adaptation(NetherGhastWard.ID).orElseThrow();

    assertThat(NetherKit.wardExplosion(nether.bench.player)).isEqualTo(ward.getExplosionReduction(ward.getMaxLevel()));
    assertThat(NetherKit.wardFireball(nether.bench.player)).isEqualTo(ward.getGhastProjectileReduction(ward.getMaxLevel()));
  }

  @Test
  void aTopLevelIronStomachLendsHerbalistsHippoItsTopLevel() {
    IronStomach stomach = nether.bench.upgrade("herbalism", IronStomach.class, 1);
    nether.bench.upgrade("herbalism", IronStomach.class, stomach.getMaxLevel());
    HerbalismHungryHippo hippo = (HerbalismHungryHippo) AdaptApi.content().adaptation(HerbalismHungryHippo.ID).orElseThrow();

    assertThat(LeechFeast.hippoBonus(nether.bench.player)).isEqualTo(2 + hippo.getMaxLevel());
  }
}
