package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairCooldowns;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerAnimationEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Lancer;
import art.arcane.adapt.content.adaptation.pickaxe.ChiselOdds;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.EternalPick;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Motherlode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Kinetics leading Pickaxe: Lunge Bore, Stone Frame and Spear Chisel. */
class PickaxePairsTest {
  private static final Id RESISTANCE = Id.minecraft("resistance");
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "pickaxe", SkillPickaxes.class);
    k.holdSpear();
    ChiselOdds.breakChance(0D);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void lungeBoreCutsATunnelAndWearsTheHotbarPickaxe() {
    k.learn(AbilitySlot.FIRST, 1, LungeBore.class);
    pickaxe();
    for (int z = 1; z <= 3; z++) {
      k.bench.world.set(0, Y, z, "stone");
      k.bench.world.set(0, Y + 1, z, "iron_ore");
    }

    k.lunge();

    assertThat(k.bench.world.blockAt(0, Y, 1).isAir()).isTrue();
    assertThat(k.bench.world.blockAt(0, Y + 1, 2).isAir()).isTrue();
    assertThat(k.bench.world.blockAt(0, Y, 3).isAir()).isFalse();
    assertThat(k.bench.player.inventory().item(1).damage()).isEqualTo(4);
  }

  @Test
  void lungeBoreNeedsAHotbarPickaxe() {
    k.learn(AbilitySlot.FIRST, 3, LungeBore.class);
    k.bench.world.set(0, Y, 1, "stone");

    k.lunge();

    assertThat(k.bench.world.blockAt(0, Y, 1).isAir()).isFalse();
  }

  @Test
  void stoneFrameKeepsResistanceOnWhileBraced() {
    k.learn(AbilitySlot.SECOND, 1, StoneFrame.class);
    k.bench.upgrade("pickaxe", EternalPick.class, 1);
    k.brace();
    k.bench.player.addEffect(EffectInstance.of(RESISTANCE, 40, 1));

    k.bench.adapt.post(new PlayerToggleSneakEvent(k.bench.player, true));
    k.bench.advance(2);
    k.bench.player.removeEffect(RESISTANCE);
    k.bench.advance(21);

    assertThat(k.bench.player.effect(RESISTANCE).amplifier()).isEqualTo(1);
  }

  @Test
  void stoneFrameNeedsResistanceToHold() {
    k.learn(AbilitySlot.SECOND, 1, StoneFrame.class);
    k.bench.upgrade("pickaxe", EternalPick.class, 1);
    k.brace();

    k.bench.adapt.post(new PlayerToggleSneakEvent(k.bench.player, true));
    k.bench.advance(23);

    assertThat(k.bench.player.hasEffect(RESISTANCE)).isFalse();
  }

  @Test
  void spearChiselKnocksOreLooseAndWearsThePickaxe() {
    SpearChisel chisel = k.learn(AbilitySlot.THIRD, 1, SpearChisel.class);
    PairCooldowns.set(chisel, 0L);
    chisel.getConfig().dropChance = 1D;
    k.bench.upgrade("kinetics", Lancer.class, 1);
    k.bench.upgrade("pickaxe", Motherlode.class, 1);
    pickaxe();
    k.bench.world.set(0, Y, 5, "iron_ore");

    strike(k.bench.world.blockAt(0, Y, 5));
    strike(k.bench.world.blockAt(0, Y, 5));

    assertThat(k.bench.count(Id.minecraft("raw_iron"))).isOne();
    assertThat(k.bench.player.inventory().item(1).damage()).isEqualTo(3);
  }

  @Test
  void aJabWithoutABlockClickUsesTheOreInReachOnlyOnce() {
    k.learn(AbilitySlot.THIRD, 1, SpearChisel.class);
    k.bench.upgrade("kinetics", Lancer.class, 1);
    k.bench.upgrade("pickaxe", Motherlode.class, 1);
    pickaxe();
    var eye = k.bench.player.eyeLocation();
    var ore = eye.position().add(eye.direction().multiply(5D)).toBlockPos();
    k.bench.world.set(ore.x(), ore.y(), ore.z(), "iron_ore");

    PlayerAnimationEvent cancelled = new PlayerAnimationEvent(k.bench.player, PlayerAnimationEvent.Animation.ARM_SWING);
    cancelled.setCancelled(true);
    k.bench.adapt.post(cancelled);
    assertThat(k.bench.player.inventory().item(1).damage()).isZero();

    k.bench.adapt.post(new PlayerAnimationEvent(k.bench.player, PlayerAnimationEvent.Animation.ARM_SWING));
    assertThat(k.bench.player.inventory().item(1).damage()).isEqualTo(3);
    strike(k.bench.world.blockAt(ore.x(), ore.y(), ore.z()));
    assertThat(k.bench.player.inventory().item(1).damage()).isEqualTo(3);
  }

  @Test
  void spearChiselCracksTheOreAsOreChiselDoes() {
    SpearChisel chisel = k.learn(AbilitySlot.THIRD, 1, SpearChisel.class);
    chisel.getConfig().dropChance = 0D;
    k.bench.upgrade("kinetics", Lancer.class, 1);
    k.bench.upgrade("pickaxe", Motherlode.class, 1);
    pickaxe();
    k.bench.world.set(0, Y, 5, "iron_ore");
    ChiselOdds.breakChance(1D);

    strike(k.bench.world.blockAt(0, Y, 5));

    assertThat(k.bench.world.blockAt(0, Y, 5).type()).isEqualTo(Id.minecraft("air"));
  }

  @Test
  void spearChiselRefusesASilkTouchPickaxe() {
    SpearChisel chisel = k.learn(AbilitySlot.THIRD, 1, SpearChisel.class);
    chisel.getConfig().dropChance = 1D;
    k.bench.upgrade("kinetics", Lancer.class, 1);
    k.bench.upgrade("pickaxe", Motherlode.class, 1);
    k.bench.player.inventory().setItem(1, FakeItem.tool("iron_pickaxe", 250).enchant("silk_touch", 1));
    k.bench.world.set(0, Y, 5, "iron_ore");

    strike(k.bench.world.blockAt(0, Y, 5));

    assertThat(k.bench.world.items()).isEmpty();
  }

  @Test
  void spearChiselNeedsOreChisel() {
    SpearChisel chisel = k.learn(AbilitySlot.THIRD, 1, SpearChisel.class);
    chisel.getConfig().dropChance = 1D;
    k.bench.upgrade("kinetics", Lancer.class, 1);
    pickaxe();
    k.bench.world.set(0, Y, 5, "iron_ore");

    strike(k.bench.world.blockAt(0, Y, 5));

    assertThat(k.bench.world.items()).isEmpty();
  }

  private void pickaxe() {
    k.bench.player.inventory().setItem(1, FakeItem.tool("iron_pickaxe", 250));
  }

  private void strike(BlockRef block) {
    k.bench.adapt.post(new PlayerInteractEvent(k.bench.player, InteractAction.LEFT_CLICK_BLOCK, Hand.MAIN_HAND,
        k.bench.player.inventory().mainHand(), block, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }
}
