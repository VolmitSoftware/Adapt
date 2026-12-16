package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.BoltHit;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeChisel;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

/** Pickaxes leading Ranged, second ability: Ore Chisel's air click sends a stone chip to chisel a far ore. */
public final class ChiselShot extends PairAbility<ChiselShot.Config> {
  static final double ARM_REACH = 5D;

  public ChiselShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("prismarine_shard"));
    requires(PickaxeSignals.ORE_CHISEL);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "+" + byLevel(getConfig().extraReachByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    if (e.action() != InteractAction.RIGHT_CLICK_AIR || e.isUseDenied()
        || (e.hand() != null && e.hand() != Hand.MAIN_HAND)) {
      return;
    }
    pressed(e.player());
  }

  private void pressed(PlayerRef player) {
    if (!player.isOnline() || getActiveLevel(player) <= 0 || !PickaxeSignals.chiselKey(player)) {
      return;
    }
    double reach = ARM_REACH + byLevel(getConfig().extraReachByLevel, getActiveLevel(player));
    Loc eye = player.eyeLocation();
    BlockRef target = player.world().rayTraceBlock(eye.position(), eye.direction(), reach, false);
    if (target == null || target.center().distanceSquared(eye) <= ARM_REACH * ARM_REACH
        || PickaxeChisel.getDropFor(target.type()) == null || !canBlockBreak(player, target.location())) {
      return;
    }
    fire(player, null, target.location(), Mutations.farmed(target));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Loc at = use.at();
    if (at == null) {
      return Outcome.MISSED;
    }
    BlockRef target = player.world().blockAt(at);
    ItemRef chip = PickaxeChisel.getDropFor(target.type());
    ItemRef hand = player.inventory().mainHand();
    if (chip == null || !ItemKinds.isPickaxe(hand) || hand.damage() + getConfig().durability >= hand.maxDamage()
        || !PickaxeChisel.admits(player, target, hand)) {
      return Outcome.MISSED;
    }
    hand.setDamage(hand.damage() + getConfig().durability);
    player.inventory().setMainHand(hand);
    Loc eye = player.eyeLocation();
    Loc center = target.center();
    ItemRef tool = hand.copy();
    if (BoltPort.current().available() && shoot(player, eye, target, chip, tool)) {
      return Outcome.INSTANT;
    }
    TradeLooks.chips(this, eye.add(0D, -0.3D, 0D), center, target.type(), 4, 8, FxKind.AESTHETIC, player);
    fx(eye, FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .sound(Sounds.BLOCK_STONE_HIT, 0.8F, 1.6F);
    if (PickaxeChisel.claimChip(target, getConfig().chipChance)) {
      target.world().dropItemNaturally(center.position(), chip);
      fx(center, FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
          .particle(Particles.itemCrack(chip), 10, 0, 0, 0, 0.1D, 0.1D)
          .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.4F, 1.5F);
    }
    PickaxeChisel.crack(player, target, tool);
    return Outcome.INSTANT;
  }

  private boolean shoot(PlayerRef player, Loc eye, BlockRef target, ItemRef chip, ItemRef tool) {
    Loc center = target.center();
    Vec3 path = center.position().subtract(eye.position());
    if (path.lengthSquared() < 1.0E-6D) {
      return false;
    }
    Id ore = target.type();
    BoltSpec spec = BoltSpec.builder(AdaptIds.EntityStyles.BOLT)
        .gravity(0.01D)
        .lifetimeTicks(30)
        .trail(AdaptParticles.ROCK_CHIP.type())
        .onHit((BoltHit hit) -> {
          hit.bolt().remove();
          BlockRef struck = hit.block();
          if (struck == null || !player.isOnline() || !player.location().sameWorld(center)
              || !struck.location().equals(target.location()) || !ore.equals(struck.type())
              || !canBlockBreak(player, struck.location()) || !PickaxeChisel.admits(player, struck, tool)) {
            return;
          }
          if (PickaxeChisel.claimChip(struck, getConfig().chipChance)) {
            struck.world().dropItemNaturally(center.position(), chip);
            cue(hit.at(), new FxCue(PickaxesDeclarations.CUE_CHIP_POP, FxArgs.builder().id("block", ore)
                    .vector("toward", eye.position()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
                (FxEmitter fallback) -> fallback
                .particle(Particles.itemCrack(chip), 10, 0, 0, 0, 0.1D, 0.1D)
                .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.4F, 1.5F));
          }
          PickaxeChisel.crack(player, struck, tool);
        })
        .build();
    if (BoltPort.current().fire(player, eye, path.normalize().multiply(1.6D), spec).isEmpty()) {
      return false;
    }
    fx(eye, FxPriority.GAMEPLAY, FxKind.AESTHETIC, player).sound(Sounds.BLOCK_STONE_HIT, 0.8F, 1.6F);
    return true;
  }

  @ConfigDescription("Ore Chisel's air click reaches a far ore and chisels it where it sits.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks of reach past arm's length at levels 1, 2 and 3.", impact = "Higher values chisel farther ores.")
    int[] extraReachByLevel = {5, 10, 15};
    @ConfigDoc(value = "Chance a far chisel knocks a chip loose.", impact = "Higher values drop more ore.")
    double chipChance = 0.3D;
    @ConfigDoc(value = "Pickaxe durability spent per far chisel.", impact = "Higher values wear the pickaxe faster.")
    int durability = 2;

    public Config() {
      cooldownMillisByLevel = new long[]{4_000L, 3_000L, 2_000L};
    }
  }
}
