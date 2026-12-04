package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.sword.SwordsLungeStrike;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;
import art.arcane.adapt.api.world.SurfacePort;
import art.arcane.adapt.api.world.SurfaceSpec;

/**
 * Swords leading Nether, third ability: a Lunge Strike over a strip of lava carries you across with a stride, and you
 * touch down on the far bank.
 */
public final class LavaLunge extends PairAbility<LavaLunge.Config> {
  private static final Id LAVA = Id.minecraft("lava");
  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");
  private static final Id SURFACE = Id.adapt("swords/lava_lunge");

  public LavaLunge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("magma_cream"));
    requires(SwordsLungeStrike.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().lavaBlocksByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef attacker) || getActiveLevel(attacker) <= 0) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null || !SwordsKit.lunging(attacker)) {
      return;
    }
    Loc bank = farBank(attacker, byLevel(getConfig().lavaBlocksByLevel, getActiveLevel(attacker)));
    if (bank != null) {
      fire(attacker, combat.target(), bank, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc bank = use.at();
    if (bank == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Vec3 gap = bank.position().subtract(player.location().position()).withY(0D);
    double distance = Math.sqrt(gap.lengthSquared());
    Vec3 stride = gap.normalize().multiply(Math.min(getConfig().maxStrideSpeed, distance * getConfig().strideSpeedPerBlock))
        .withY(getConfig().strideLift);
    player.addEffect(EffectInstance.of(FIRE_RESISTANCE, getConfig().fireResistanceTicks, 0).withParticles(false));
    long landingTicks = getConfig().landingTicksBase + Math.round(distance * getConfig().landingTicksPerBlock);
    if (SurfacePort.current().grant(player, new SurfaceSpec(SURFACE, SurfaceSpec.Medium.LAVA, 1.5D,
        (int) landingTicks + 10)).isPresent() && LungeHelpers.LUNGE_PUSH.push(player, stride)) {
      fx(player.location(), FxPriority.COMBAT, FxKind.AESTHETIC, player)
          .chord(Sounds.BLOCK_LAVA_POP, 0.7F, 1.2F, Sounds.ITEM_TRIDENT_RIPTIDE_1, 0.4F, 1.6F);
      return Outcome.INSTANT;
    }
    AdaptApi.scheduler().runEntity(player, () -> {
      if (player.isOnline()) {
        player.setVelocity(stride);
      }
    }, 1L);
    AdaptApi.scheduler().runEntity(player, () -> touchDown(player, bank), landingTicks);
    cue(player.location(), new FxCue(SwordsPairCues.LAVA_STRIDE, FxArgs.builder().vector("direction", player.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
        .burst(Particles.FLAME, 12, 0.4D)
        .chord(Sounds.BLOCK_LAVA_POP, 0.7F, 1.2F, Sounds.ITEM_TRIDENT_RIPTIDE_1, 0.4F, 1.6F));
    return Outcome.INSTANT;
  }

  private void touchDown(PlayerRef player, Loc bank) {
    if (!player.isOnline() || player.isDead() || !overLava(player.location())) {
      return;
    }
    Loc at = player.location();
    player.teleport(bank.withRotation(at.yaw(), at.pitch()), TeleportCause.PLUGIN);
  }

  /** The first spot past a strip of at most {@code most} lava blocks straight ahead where you can stand, or null. */
  static @Nullable Loc farBank(PlayerRef player, int most) {
    Vec3 facing = LungeHelpers.facing(player);
    Loc feet = player.location();
    int lava = 0;
    for (int step = 1; step <= most + 3; step++) {
      Loc column = feet.add(facing.multiply(step));
      if (overLava(column)) {
        lava++;
        if (lava > most) {
          return null;
        }
        continue;
      }
      if (lava == 0) {
        if (step >= 2) {
          return null;
        }
        continue;
      }
      Loc spot = new Loc(column.world(), column.blockX() + 0.5D, column.blockY(), column.blockZ() + 0.5D);
      if (LungeHelpers.standable(spot)) {
        return spot;
      }
      if (LungeHelpers.standable(spot.add(0D, 1D, 0D))) {
        return spot.add(0D, 1D, 0D);
      }
      return null;
    }
    return null;
  }

  private static boolean overLava(Loc at) {
    WorldRef world = at.world();
    return LAVA.equals(world.blockAt(at).type()) || LAVA.equals(world.blockAt(at.add(0D, -1D, 0D)).type());
  }

  @ConfigDescription("A Lunge Strike over lava carries you across to the far bank.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Widest strip of lava the lunge crosses at levels 1, 2 and 3, in blocks.", impact = "Higher values cross wider lava.")
    int[] lavaBlocksByLevel = {3, 4, 5};
    @ConfigDoc(value = "Forward speed per block of distance to the far bank.", impact = "Higher values throw you harder across.")
    double strideSpeedPerBlock = 0.22D;
    @ConfigDoc(value = "Most forward speed of the stride.", impact = "Higher values allow longer leaps.")
    double maxStrideSpeed = 1.6D;
    @ConfigDoc(value = "Upward speed of the stride.", impact = "Higher values arc the stride higher.")
    double strideLift = 0.42D;
    @ConfigDoc(value = "Fire Resistance given for the crossing, in ticks.", impact = "Higher values guard you longer against the lava.")
    int fireResistanceTicks = 60;
    @ConfigDoc(value = "Ticks before a short stride is set down on the far bank.", impact = "Higher values give the stride more time to land on its own.")
    long landingTicksBase = 10L;
    @ConfigDoc(value = "Ticks added per block of distance before the stride is set down.", impact = "Higher values give longer strides more time.")
    double landingTicksPerBlock = 2D;
  }
}
