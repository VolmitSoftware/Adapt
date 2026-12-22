package art.arcane.adapt.content.mutation.pairs.rift;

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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.world.BreakWaveSpec;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeAutosmelt;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeVein;
import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Rift leading Pickaxe, second ability: with a pickaxe in the main hand, an ender pearl thrown from the off hand becomes
 * a taglock. When it strikes a natural ore in range, it does not carry you: the ore and its vein crack and break with
 * that pickaxe, and the drops fly back along the tether into your inventory. A pearl thrown from the main hand, or
 * while burning or falling, always carries you.
 */
public final class OreTaglock extends PairAbility<OreTaglock.Config> {
  private static final Id CUE = Id.adapt("rift/ore_taglock");
  private static final Id STRIKE = Id.adapt("rift/ore_taglock_strike");
  /** Ticks the pull line outlasts the vein's crack: the crack stages, the drops' flight home and a short hold. */
  static final int PULL_TAIL_TICKS = 8 + 10 + 4;

  private static final Id AIR = Id.minecraft("air");
  private static final Id SILK_TOUCH = Id.minecraft("silk_touch");
  private static final int VEIN_RADIUS = 4;
  private static final float SAFE_FALL = 3F;
  private final Map<UUID, Throw> throwsByPlayer = playerState();

  public OreTaglock(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("raw_iron"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
    statLore(v, vein(level), 2);
  }

  /**
   * A pickaxe has no use action, so a pearl launched with one in the main hand came from the off hand. Escape throws
   * (burning or falling) are never taken.
   */
  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef pearl = e.projectile();
    if (e.isCancelled() || !RiftPearlRicochets.ENDER_PEARL.equals(pearl.type())
        || !(pearl.shooter() instanceof PlayerRef player)) {
      return;
    }
    ItemRef main = player.inventory().mainHand();
    if (getActiveLevel(player) > 0 && ItemKinds.isPickaxe(main) && !player.isInLava() && player.fireTicks() <= 0
        && player.fallDistance() <= SAFE_FALL) {
      throwsByPlayer.put(player.uuid(), new Throw(pearl.uuid(), main.copy()));
    } else {
      throwsByPlayer.remove(player.uuid());
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = RiftPearlRicochets.pearlThrower(e);
    if (e.isCancelled() || player == null) {
      return;
    }
    Throw thrown = throwsByPlayer.get(player.uuid());
    BlockRef ore = e.hitBlock();
    if (thrown == null || !thrown.pearl().equals(e.projectile().uuid()) || !PickaxeVein.isOre(ore.type())) {
      return;
    }
    throwsByPlayer.remove(player.uuid());
    fire(player, null, ore.center(), Mutations.farmed(ore), new Strike(e, thrown.pick()));
  }

  @Override
  public Outcome run(BlockUse use) {
    Strike strike = context(Strike.class);
    PlayerRef player = use.player();
    if (strike == null) {
      return Outcome.MISSED;
    }
    BlockRef ore = strike.hit().hitBlock();
    ItemRef pick = strike.pick();
    double range = byLevel(getConfig().rangeByLevel, use.level());
    if (!PickaxeVein.isOre(ore.type()) || !ore.isPreferredTool(pick) || !ore.location().sameWorld(player.location())
        || player.location().distanceSquared(ore.center()) > range * range || !canBlockBreak(player, ore.location())) {
      return Outcome.MISSED;
    }
    List<BlockRef> blocks = new ArrayList<>();
    blocks.add(ore);
    for (BlockRef sibling : PickaxeVein.siblings(this, player, ore, VEIN_RADIUS, vein(use.level()))) {
      if (!Mutations.farmed(sibling)) {
        blocks.add(sibling);
      }
    }
    strike.hit().setCancelled(true);
    strikeFx(player, strike.hit(), ore);
    strike.hit().projectile().remove();
    if (BreakWavePort.current().available()) {
      RiftFidelity.tether(player, "ore-pull", RiftFidelity.hand(player), ore.center(), pullTicks(blocks.size()));
      crack(player, blocks, pick);
      return Outcome.INSTANT;
    }
    for (BlockRef block : blocks) {
      for (ItemRef drop : smelted(player, block.type(), pick, block.drops(pick, player))) {
        RiftTaglockMarks.give(player, drop);
      }
      block.setType(AIR, true);
    }
    Loc chest = player.location().add(0D, 1.1D, 0D);
    cue(ore.center(), new FxCue(CUE, RiftCues.path(ore.center(), chest)), FxPriority.TRANSITION, FxKind.AESTHETIC,
        player, (FxEmitter cueFx) -> {
          cueFx.particle(Particles.REVERSE_PORTAL, 14, 0, 0, 0, 0.35D, 0.05D).sound(Sounds.BLOCK_STONE_BREAK, 0.8F, 0.8F);
          RiftCues.threadRig(this, ore.center(), chest, player);
        });
    fx(player, FxPriority.TRANSITION, FxKind.AESTHETIC, player).sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.5F, 1.6F);
    return Outcome.INSTANT;
  }

  /** How long the pull line from the hand holds for a vein of {@code blocks}: one block cracks a tick, then the tail. */
  static int pullTicks(int blocks) {
    return Math.max(0, blocks - 1) + PULL_TAIL_TICKS;
  }

  /** The pearl bursts on the struck face: a slit lying in it, chips of the ore and the ore's own hit sound. */
  private void strikeFx(PlayerRef player, ProjectileHitEvent hit, BlockRef ore) {
    BlockFace face = hit.hitFace() == null ? BlockFace.UP : hit.hitFace();
    Loc at = RiftPearlRicochets.facePoint(hit.projectile().location(), ore, face);
    Id sound = RiftPairs.blockSound(ore.state().breakSound(), "hit");
    FxArgs args = FxArgs.builder().vector("normal", new Vec3(face.dx(), face.dy(), face.dz())).id("block", ore.type())
        .id("hit", sound).build();
    cue(at, new FxCue(STRIKE, args), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> cueFx
        .particle(Particles.blockCrack(ore.state()), 8, face.dx() * 0.1D, face.dy() * 0.1D, face.dz() * 0.1D, 0.2D, 0.05D)
        .particle(Particles.REVERSE_PORTAL, 4, 0D, 0D, 0D, 0.1D, 0.02D)
        .sound(sound, 0.6F, 0.9F)
        .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.4F, 1.5F));
  }

  /** The ores crack through their stages one a tick and break, and the drops fly back along the tether. */
  private void crack(PlayerRef player, List<BlockRef> blocks, ItemRef pick) {
    BlockRef first = blocks.getFirst();
    Id type = first.type();
    AdaptApi.scheduler().runAt(first.location(), () -> BreakWavePort.current().start(player, blocks,
        new BreakWaveSpec(1, 8, (BlockRef block) -> {
          if (!block.type().equals(type)) {
            return;
          }
          List<ItemRef> drops = smelted(player, type, pick, block.drops(pick, player));
          Loc at = block.center();
          block.setType(AIR, true);
          AdaptApi.scheduler().runEntity(player, () -> {
            for (ItemRef drop : drops) {
              RiftTaglockMarks.give(player, drop);
              RiftFidelity.toPlayer(this, player, drop.copyWithAmount(1), at);
            }
          });
        }, () -> RiftFidelity.clearMark(player, "ore-pull"))));
  }

  /** The drops with raw ores turned into ingots when Autosmelt works for the player and the pick has no Silk Touch. */
  private static List<ItemRef> smelted(PlayerRef player, Id ore, ItemRef pick, List<ItemRef> drops) {
    PickaxeAutosmelt autosmelt = owned(PickaxeAutosmelt.ID, PickaxeAutosmelt.class);
    Id ingot = PickaxeAutosmelt.getIngotFor(ore);
    if (ingot == null || pick.enchantments().containsKey(SILK_TOUCH) || Mutations.workingLevel(autosmelt, player) <= 0) {
      return drops;
    }
    List<ItemRef> out = new ArrayList<>(drops.size());
    for (ItemRef drop : drops) {
      out.add(PickaxeAutosmelt.isNativeRawDrop(ore, drop.type())
          ? AdaptApi.platform().host().items().create(ingot, drop.amount()) : drop);
    }
    return out;
  }

  private int vein(int level) {
    return Math.max(1, byLevel(getConfig().veinByLevel, level));
  }

  /** The last pearl a player threw from the off hand with a pickaxe out, and that pickaxe. */
  private record Throw(UUID pearl, ItemRef pick) {
  }

  private record Strike(ProjectileHitEvent hit, ItemRef pick) {
  }

  @ConfigDescription("With a pickaxe in hand, a pearl thrown from the off hand mines the ore it strikes and its vein into your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest an ore can be from you when the pearl strikes it, at levels 1, 2 and 3, in blocks.", impact = "Higher values mine ores from farther away.")
    double[] rangeByLevel = {24D, 36D, 48D};
    @ConfigDoc(value = "Ore blocks one pearl mines, the struck ore included, at levels 1, 2 and 3.", impact = "Higher values take more of the vein with each pearl.")
    int[] veinByLevel = {5, 9, 14};

    public Config() {
      cooldownMillisByLevel = new long[]{18_000L, 12_000L, 7000L};
    }
  }
}
