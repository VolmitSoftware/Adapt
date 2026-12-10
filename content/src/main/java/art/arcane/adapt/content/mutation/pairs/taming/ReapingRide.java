package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismDropToInventory;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowables;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismReplant;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Taming leading Herbalism, second ability: riding one of your mounts across ripe crops harvests and replants them as
 * you pass, as Harvest & Replant does from the saddle.
 */
public final class ReapingRide extends PairAbility<ReapingRide.Config> {
  private static final Id AIR = Id.minecraft("air");
  /** A mount in a field stands on farmland, 15/16 high, so the crop block is the one half a block above its feet. */
  private static final double CROP_PROBE_LIFT = 0.5D;

  public ReapingRide(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_hoe"));
    requires(HerbalismReplant.ID);
    setInterval(250);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().widthByLevel, level), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && player.vehicle() != null) {
        AdaptApi.scheduler().runEntity(player, () -> {
          LivingRef mount = mount(player);
          if (mount != null) {
            fire(player, null, mount.location(), false, mount);
          }
        });
      }
    }
  }

  /** The mount of yours the player rides, or null. */
  private static @Nullable LivingRef mount(PlayerRef player) {
    return player.vehicle() instanceof LivingRef mount && PetEvents.ownedBy(mount, player) ? mount : null;
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef mount = context(LivingRef.class);
    return mount != null && reapUnder(use.player(), mount, use.level()) > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  /** Reaps and replants the ripe crops in the row under {@code mount}; returns how many. */
  int reapUnder(PlayerRef player, LivingRef mount, int level) {
    if (PetEvents.level(HerbalismReplant.ID, player) <= 0) {
      return 0;
    }
    Vec3 facing = mount.location().direction().withY(0);
    Vec3 side = facing.lengthSquared() < 1.0E-4D ? new Vec3(1D, 0D, 0D) : new Vec3(-facing.z(), 0D, facing.x()).normalize();
    int width = byLevel(getConfig().widthByLevel, level);
    boolean toInventory = level >= getConfig().inventoryLevel && PetEvents.level(HerbalismDropToInventory.ID, player) > 0;
    List<BlockRef> ripe = new ArrayList<>();
    for (int lane = 0; lane < width; lane++) {
      int offset = lane - ((width - 1) / 2);
      Loc at = mount.location().add(side.x() * offset, CROP_PROBE_LIFT, side.z() * offset);
      BlockRef crop = at.world().blockAt(at);
      if (ripe(player, crop)) {
        ripe.add(crop);
      }
    }
    if (GuardFx.breakWave(player, ripe, (BlockRef crop) -> {
      if (ripe(player, crop)) {
        reap(player, crop, toInventory, true);
      }
    })) {
      return ripe.size();
    }
    for (BlockRef crop : ripe) {
      reap(player, crop, toInventory, false);
    }
    return ripe.size();
  }

  private boolean ripe(PlayerRef player, BlockRef crop) {
    BlockStateRef state = crop.state();
    return HerbalismGrowables.isCrop(crop.type()) && state.maxAge() > 0 && state.age() >= state.maxAge()
        && canBlockBreak(player, crop.location());
  }

  /**
   * Harvests and replants {@code crop}; in a wave the drops fly to the rider and land at the rider's feet. The replant
   * takes one seed from the harvest, else one from the rider's inventory, else the ground is left bare.
   */
  private void reap(PlayerRef player, BlockRef crop, boolean toInventory, boolean wave) {
    BlockStateRef state = crop.state();
    Id seed = state.placementItem();
    boolean replanted = false;
    for (ItemRef drop : crop.drops(player.inventory().mainHand(), player)) {
      if (!replanted && drop.type().equals(seed) && drop.amount() > 0) {
        drop.setAmount(drop.amount() - 1);
        replanted = true;
        if (drop.amount() <= 0) {
          continue;
        }
      }
      if (wave && !toInventory && GuardFx.flyIn(drop, crop.center(), player)) {
        ItemEntityRef landed = player.world().dropItemNaturally(player.location().position(), drop);
        if (landed != null) {
          landed.setOwner(player.uuid());
        }
        continue;
      }
      if (toInventory) {
        GuardFx.flyIn(drop, crop.center(), player);
        for (ItemRef left : player.inventory().addItem(drop)) {
          crop.world().dropItemNaturally(crop.center().position(), left);
        }
      } else {
        ItemEntityRef dropped = crop.world().dropItemNaturally(crop.center().position(), drop);
        if (dropped != null) {
          dropped.setOwner(player.uuid());
        }
      }
    }
    if (replanted || player.inventory().removeItem(seed, 1) == 1) {
      crop.setState(state.with("age", "0"), false);
    } else {
      crop.setType(AIR, false);
    }
    GuardFx.cue(this, crop.center(), TamingDeclarations.CUE_REAP, FxArgs.builder().build(), FxPriority.TRAIL, player,
        (FxEmitter fx) -> fx.burst(Particles.HAPPY_VILLAGER, 2, 0.3D));
  }

  @ConfigDescription("Riding your mount over ripe crops harvests and replants them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Width of the harvested row at levels 1, 2 and 3, in blocks.", impact = "Higher values reap wider rows.")
    int[] widthByLevel = {1, 2, 3};
    @ConfigDoc(value = "Ability level from which the harvest goes into your inventory with Hoe Drop to Inventory.", impact = "Lower values store harvests sooner.")
    int inventoryLevel = 2;
  }
}
