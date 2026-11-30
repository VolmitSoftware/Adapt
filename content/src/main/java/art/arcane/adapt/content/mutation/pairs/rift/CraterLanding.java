package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.List;
import java.util.UUID;

/**
 * Rift leading Excavation, first ability: a pearl landing on soft ground blows out a hollow under you, and the loose
 * soil flies at nearby mobs as clods.
 */
public final class CraterLanding extends PairAbility<CraterLanding.Config> {
  public CraterLanding(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("coarse_dirt"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    int width = byLevel(getConfig().widthByLevel, level);
    statLore(v, width + " x " + width, 1);
    statLore(v, byLevel(getConfig().clodsByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !RiftMoves.isPearl(e)) {
      return;
    }
    RiftArrivals.afterArrival(e, (RiftArrivals.Arrival arrival) -> fire(player, null, player.location(), false));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Loc at = player.location();
    WorldRef world = at.world();
    int width = byLevel(getConfig().widthByLevel, use.level());
    int minX = (int) Math.floor(at.x() - ((width - 1) / 2D));
    int minZ = (int) Math.floor(at.z() - ((width - 1) / 2D));
    int y = at.blockY() - 1;
    if (!ExcavationSoftFall.isSoftGround(world.blockAt(at.blockX(), y, at.blockZ()).type())) {
      return Outcome.MISSED;
    }
    ItemRef tool = player.inventory().mainHand();
    int broken = 0;
    for (int x = minX; x < minX + width; x++) {
      for (int z = minZ; z < minZ + width; z++) {
        BlockRef block = world.blockAt(x, y, z);
        if (ExcavationSoftFall.isSoftGround(block.type()) && AdaptApi.scheduler().owns(block.location())
            && canBlockBreak(player, block.location())
            && block.breakNaturally(tool)) {
          broken++;
        }
      }
    }
    if (broken == 0) {
      return Outcome.MISSED;
    }
    Loc crater = new Loc(world, at.x(), y + 0.5D, at.z());
    fx(crater, FxPriority.COMBAT, FxKind.AESTHETIC, player)
        .burst(Particles.POOF, 10, width * 0.5D)
        .sound(Sounds.BLOCK_ROOTED_DIRT_BREAK, 1F, 0.7F);
    hurl(player, crater, byLevel(getConfig().clodsByLevel, use.level()));
    return Outcome.INSTANT;
  }

  private void hurl(PlayerRef player, Loc crater, int clods) {
    UUID owner = player.uuid();
    List<LivingRef> targets = RiftArrivals.nearest(crater, getConfig().clodRange, clods, LivingRef.class,
        (LivingRef living) -> !living.uuid().equals(owner) && !owner.equals(living.tameOwner())
            && (living instanceof PlayerRef ? canPVP(player, living.location()) : canPVE(player, living))
            && !isProtectedFriendly(player, living));
    if (targets.isEmpty()) {
      return;
    }
    for (int index = 0; index < targets.size(); index++) {
      LivingRef target = targets.get(index);
      int landed = (clods / targets.size()) + (index < clods % targets.size() ? 1 : 0);
      Loc aim = target.location().add(0D, target.height() * 0.5D, 0D);
      fx(crater, FxPriority.COMBAT, FxKind.AESTHETIC, player)
          .line(Particles.ASH, aim.x() - crater.x(), aim.y() - crater.y(), aim.z() - crater.z(), 4 + (2 * landed));
      double damage = landed * getConfig().clodDamage;
      AdaptApi.scheduler().runEntity(target, () -> {
        if (target.isValid() && !target.isDead()) {
          AbilityDamage.deal(target, damage, player);
        }
      });
    }
  }

  @ConfigDescription("A pearl landing on soft ground blows out a hollow under you and hurls the soil at mobs.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Width of the hollow in blocks at levels 1, 2 and 3.", impact = "Higher values blow out more ground.")
    int[] widthByLevel = {1, 2, 3};
    @ConfigDoc(value = "Clods thrown at levels 1, 2 and 3, shared among the nearest mobs.", impact = "Higher values hit harder in total.")
    int[] clodsByLevel = {2, 4, 6};
    @ConfigDoc(value = "Damage of one clod; the clods that hit one mob land as one hit.", impact = "Higher values make each clod hurt more.")
    double clodDamage = 3D;
    @ConfigDoc(value = "Blocks from the hollow within which mobs are hit.", impact = "Higher values reach mobs farther away.")
    double clodRange = 8D;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
