package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.agility.AgilityWallJump;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pickaxes leading Agility, first ability: mining the block above you while you cling to a shaft wall with Wall Jump
 * lifts you one block, a few times per climb, so a vertical shaft is climbed as it is cut.
 */
public final class ChimneyClimb extends PairAbility<ChimneyClimb.Config> {
  private final Map<UUID, Integer> lifts = new ConcurrentHashMap<>();

  public ChimneyClimb(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("scaffolding"));
    requires(AgilityWallJump.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().liftsByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    if (player.isOnGround()) {
      lifts.remove(player.uuid());
    }
    Loc feet = player.location();
    if (e.block().x() != feet.blockX() || e.block().z() != feet.blockZ() || e.block().y() != feet.blockY() + 2
        || player.isOnGround() || !player.isSneaking() || !ItemKinds.isPickaxe(player.inventory().mainHand())
        || getActiveLevel(player) <= 0 || PickaxeSignals.active(AgilityWallJump.ID, player) == null) {
      return;
    }
    fire(player, null, e.block().center(), false);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    lifts.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int used = lifts.getOrDefault(player.uuid(), 0);
    if (used >= byLevel(getConfig().liftsByLevel, use.level())) {
      return Outcome.MISSED;
    }
    lifts.put(player.uuid(), used + 1);
    Vec3 lift = new Vec3(0D, getConfig().lift, 0D);
    if (!MotionLedger.port().available() || !MotionLedger.port().impulse(player, lift)) {
      player.setVelocity(lift);
    }
    player.setFallDistance(0F);
    cue(player.location(), new FxCue(PickaxesDeclarations.CUE_CLIMB_KICK, FxArgs.EMPTY), FxPriority.TRANSITION,
        FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .particle(Particles.CLOUD, 4, 0, 0.1D, 0, 0.2D, 0.02D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Mining the block above you while clinging to a shaft wall lifts you a block.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Lifts given during one climb at levels 1, 2 and 3.", impact = "Higher values climb taller shafts.")
    int[] liftsByLevel = {4, 6, 8};
    @ConfigDoc(value = "Upward speed of each lift.", impact = "Higher values lift you faster; about 0.42 lifts one block.")
    double lift = 0.42D;
  }
}
